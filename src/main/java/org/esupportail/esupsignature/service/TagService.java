package org.esupportail.esupsignature.service;

import java.util.stream.Collectors;
import org.esupportail.esupsignature.entity.Tag;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.dto.page.user.signbook.SignBookTagColumnDto;
import org.esupportail.esupsignature.repository.TagRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.*;

@Service
public class TagService {

    private final TagRepository tagRepository;

    public TagService(TagRepository tagRepository) {
        this.tagRepository = tagRepository;
    }

    @Transactional
    public Page<Tag> getAllTags(Pageable pageable) {
        return tagRepository.findAll(pageable);
    }

    @Transactional
    public Tag createTag(String name, String color) {
        Tag tag = new Tag(name, color);
        tagRepository.save(tag);
        return tag;
    }

    @Transactional
    public void updateTag(Long id, Tag tag, Long parentId) {
        tagRepository.findById(id).ifPresent(t -> {
            t.setParentTag(resolveParent(id, parentId));
            t.setName(tag.getName());
            setColor(t, tag.getColor());
            t.setAvailableForRequests(tag.isAvailableForRequests() && t.getParentTag() == null && tagRepository.existsByParentTagId(id));
        });
    }

    @Transactional
    public void deleteTag(Long id) {
        Tag tag = tagRepository.findById(id).orElseThrow();
        if (tagRepository.existsByParentTagId(id) || tagRepository.isUsedByWorkflow(id) || tagRepository.isUsedBySignBook(id)) {
            throw new IllegalArgumentException("admin.tags.error.used");
        }
        tagRepository.delete(tag);
    }

    @Transactional
    public Tag createTag(Tag tag, Long parentId) {
        tag.setId(null);
        tag.setParentTag(resolveParent(null, parentId));
        setColor(tag, tag.getColor());
        tag.setAvailableForRequests(false);
        return tagRepository.save(tag);
    }

    private void setColor(Tag tag, String color) {
        if (tag.getParentTag() != null) {
            tag.setColor(tag.getParentTag().getColor());
        } else {
            tag.setColor(color);
        }
    }

    private Tag resolveParent(Long id, Long parentId) {
        if (parentId == null) {
            return null;
        }
        Tag parent = tagRepository.findById(parentId)
                .orElseThrow(() -> new IllegalArgumentException("admin.tags.error.parent"));
        Set<Long> visited = new HashSet<>();
        Tag current = parent;
        while (current != null) {
            if (Objects.equals(id, current.getId()) || !visited.add(current.getId())) {
                throw new IllegalArgumentException("admin.tags.error.cycle");
            }
            current = current.getParentTag();
        }
        if (parent.getParentTag() != null || (id != null && tagRepository.existsByParentTagId(id))) {
            throw new IllegalArgumentException("admin.tags.error.depth");
        }
        return parent;
    }

    /** Match every selected branch against the assigned tags and their ancestors. */
    public static boolean matchesTags(Collection<Tag> sourceTags, Collection<Long> expectedTagIds) {
        if (expectedTagIds.isEmpty()) {
            return true;
        }
        Set<Long> matchingIds = new HashSet<>();
        Set<Tag> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        if (sourceTags != null) {
            for (Tag tag : sourceTags) {
                Tag current = tag;
                while (current != null && visited.add(current)) {
                    if (current.getId() != null) {
                        matchingIds.add(current.getId());
                    }
                    current = current.getParentTag();
                }
            }
        }
        return matchingIds.containsAll(expectedTagIds);
    }

    public String getDisplayName(Tag tag) {
        LinkedList<String> names = new LinkedList<>();
        Set<Tag> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        Set<Long> visitedIds = new HashSet<>();
        Tag current = tag;
        while (current != null && visited.add(current)) {
            if (current.getId() != null && !visitedIds.add(current.getId())) {
                break;
            }
            names.addFirst(StringUtils.capitalize(Objects.toString(current.getName(), "")));
            current = current.getParentTag();
        }
        return String.join(" - ", names);
    }

    public Set<Long> getParentTagIds() {
        return tagRepository.findParentTagIds();
    }

    @Transactional(readOnly = true)
    public List<Tag> getWorkflowTagOptions(Collection<Tag> existingTags) {
        Set<Long> parentIds = getParentTagIds();
        Set<Long> existingIds = existingTags.stream().map(Tag::getId).collect(Collectors.toSet());
        return tagRepository.findAll(Pageable.unpaged()).stream()
                .filter(tag -> !parentIds.contains(tag.getId()) || existingIds.contains(tag.getId()))
                .toList();
    }

    public void validateWorkflowTags(Collection<Tag> tags, Collection<Tag> existingTags) {
        Set<Long> parentIds = getParentTagIds();
        Set<Long> existingIds = existingTags.stream().map(Tag::getId).collect(Collectors.toSet());
        for (Tag tag : tags) {
            if (parentIds.contains(tag.getId()) && !existingIds.contains(tag.getId())) {
                throw new IllegalArgumentException("admin.tags.error.workflowParent");
            }
        }
    }

    private boolean isAvailableForRequests(Tag tag) {
        return tag.getParentTag() != null && tag.getParentTag().getParentTag() == null
                && tag.getParentTag().isAvailableForRequests();
    }

    @Transactional(readOnly = true)
    public List<SignBookTagColumnDto.TagDto> getRequestTagOptions(SignBook signBook) {
        List<Long> selectedIds = signBook.getTags().stream().map(Tag::getId).toList();
        if (selectedIds.isEmpty()) {
            selectedIds = List.of(-1L);
        }
        return tagRepository.findRequestTagOptions(selectedIds).stream()
                .map(tag -> new SignBookTagColumnDto.TagDto(tag.getId(), getDisplayName(tag), tag.getDisplayColor()))
                .sorted(Comparator.comparing(SignBookTagColumnDto.TagDto::getName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<Tag> resolveRequestTags(SignBook signBook, List<Long> tagIds) {
        return resolveRequestTags(signBook, tagIds, false);
    }

    @Transactional(readOnly = true)
    public List<Tag> resolveRequestTags(SignBook signBook, List<Long> tagIds, boolean ignoreUnknownIds) {
        if (signBook.getLiveWorkflow() != null && signBook.getLiveWorkflow().getWorkflow() != null) {
            throw new IllegalArgumentException("signbooks.tags.error.workflow");
        }
        if (tagIds == null || tagIds.isEmpty()) {
            return List.of();
        }
        Set<Long> selectedIds = new LinkedHashSet<>(tagIds);
        Map<Long, Tag> tagsById = tagRepository.findWithParentByIdIn(selectedIds).stream()
                .collect(Collectors.toMap(Tag::getId, tag -> tag));
        if (ignoreUnknownIds && tagsById.isEmpty()) {
            return List.of();
        }
        Set<Long> existingIds = signBook.getTags().stream().map(Tag::getId).collect(Collectors.toSet());
        Set<Long> parentIds = getParentTagIds();
        List<Tag> resolved = new ArrayList<>();
        for (Long id : selectedIds) {
            Tag tag = tagsById.get(id);
            if (tag == null) {
                if (ignoreUnknownIds) {
                    continue;
                }
                throw new IllegalArgumentException("signbooks.tags.error.forbidden");
            }
            if (!existingIds.contains(id) && (parentIds.contains(id) || !isAvailableForRequests(tag))) {
                throw new IllegalArgumentException("signbooks.tags.error.forbidden");
            }
            resolved.add(tag);
        }
        return resolved;
    }

    public Map<Long, Long> getColumnFilters(Map<String, String> requestParams) {
        Map<Long, Long> filters = new LinkedHashMap<>();
        requestParams.forEach((name, value) -> {
            if (name.startsWith("tagFilter.") && value != null && !value.isBlank()) {
                try {
                    filters.put(Long.valueOf(name.substring("tagFilter.".length())), Long.valueOf(value));
                } catch (NumberFormatException exception) {
                    filters.put(-1L, -1L);
                }
            }
        });
        return filters;
    }

    @Transactional(readOnly = true)
    public List<SignBookTagColumnDto> getSignBookTagColumns(Map<Long, Long> filters) {
        List<Tag> tags = tagRepository.findAll(Pageable.unpaged()).getContent();
        Map<Long, List<SignBookTagColumnDto.TagDto>> values = getTagColumnValues(tags);
        List<SignBookTagColumnDto> columns = new ArrayList<>();
        for (Tag tag : tags) {
            if (values.containsKey(tag.getId())) {
                SignBookTagColumnDto column = new SignBookTagColumnDto();
                column.setId(tag.getId());
                column.setName(getDisplayName(tag));
                column.setTags(values.get(tag.getId()));
                column.setSelectedTagId(filters.get(tag.getId()));
                columns.add(column);
            }
        }
        columns.sort(Comparator.comparing(SignBookTagColumnDto::getName, String.CASE_INSENSITIVE_ORDER));
        columns.forEach(column -> column.getTags().sort(Comparator.comparing(SignBookTagColumnDto.TagDto::getName, String.CASE_INSENSITIVE_ORDER)));
        return columns;
    }

    @Transactional(readOnly = true)
    public List<List<Long>> getTagFilterBranches(Map<Long, Long> filters) {
        if (filters.isEmpty()) {
            return List.of();
        }
        List<Tag> tags = tagRepository.findAll(Pageable.unpaged()).getContent();
        Map<Long, List<SignBookTagColumnDto.TagDto>> columns = getTagColumnValues(tags);
        List<List<Long>> branches = new ArrayList<>();
        filters.forEach((parentId, selectedId) -> {
            boolean valid = columns.getOrDefault(parentId, List.of()).stream()
                    .anyMatch(tag -> Objects.equals(tag.getId(), selectedId));
            if (valid) {
                branches.add(tags.stream().filter(tag -> matchesTags(List.of(tag), List.of(selectedId)))
                        .map(Tag::getId).toList());
            } else {
                branches.add(List.of());
            }
        });
        return branches;
    }

    public static Map<Long, List<SignBookTagColumnDto.TagDto>> getTagColumnValues(Collection<Tag> tags) {
        Map<Long, List<SignBookTagColumnDto.TagDto>> columns = new LinkedHashMap<>();
        for (Tag tag : tags) {
            Set<Long> visited = new HashSet<>();
            visited.add(tag.getId());
            Tag parent = tag.getParentTag();
            String name = StringUtils.capitalize(Objects.toString(tag.getName(), ""));
            while (parent != null && visited.add(parent.getId())) {
                if (parent.getParentTag() == null) {
                    List<SignBookTagColumnDto.TagDto> values = columns.computeIfAbsent(parent.getId(), id -> new ArrayList<>());
                    if (values.stream().noneMatch(value -> Objects.equals(value.getId(), tag.getId()))) {
                        values.add(new SignBookTagColumnDto.TagDto(tag.getId(), name, tag.getDisplayColor()));
                    }
                }
                name = StringUtils.capitalize(Objects.toString(parent.getName(), "")) + " - " + name;
                parent = parent.getParentTag();
            }
        }
        return columns;
    }

    public Tag getById(Long id) {
        return tagRepository.findById(id).orElseThrow();
    }
}
