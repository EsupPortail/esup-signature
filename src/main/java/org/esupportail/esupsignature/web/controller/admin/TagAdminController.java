package org.esupportail.esupsignature.web.controller.admin;

import org.esupportail.esupsignature.dto.ui.global.UiMessageDto;
import org.esupportail.esupsignature.entity.Tag;
import org.esupportail.esupsignature.service.TagService;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.InitBinder;

@RequestMapping("/admin/tags")
@Controller
public class TagAdminController {

    @ModelAttribute("adminMenu")
    String getCurrentMenu() {
        return "active";
    }

    @ModelAttribute("activeMenu")
    public String getActiveMenu() {
        return "tags";
    }

    private final TagService tagService;
    private final MessageSource messageSource;

    public TagAdminController(TagService tagService, MessageSource messageSource) {
        this.tagService = tagService;
        this.messageSource = messageSource;
    }

    @InitBinder
    public void initBinder(WebDataBinder binder) {
        binder.setAllowedFields("name", "color", "availableForRequests");
    }

    @GetMapping
    public String list(Model model, @PageableDefault(size = 10) Pageable pageable) {
        List<Tag> allTags = new ArrayList<>(tagService.getAllTags(Pageable.unpaged()).getContent());
        allTags.sort(Comparator.comparing(tagService::getDisplayName, String.CASE_INSENSITIVE_ORDER));
        model.addAttribute("parentTags", allTags.stream().filter(tag -> tag.getParentTag() == null).toList());
        Page<Tag> tags;
        if (pageable.isPaged()) {
            int start = (int) Math.min(pageable.getOffset(), allTags.size());
            int end = (int) Math.min((long) start + pageable.getPageSize(), allTags.size());
            tags = new PageImpl<>(allTags.subList(start, end), pageable, allTags.size());
        } else {
            tags = new PageImpl<>(allTags);
        }
        model.addAttribute("tags", tags);
        model.addAttribute("parentTagIds", allTags.stream().filter(tag -> tag.getParentTag() != null)
                .map(tag -> tag.getParentTag().getId()).collect(Collectors.toSet()));
        model.addAttribute("tagLabels", allTags.stream()
                .collect(Collectors.toMap(Tag::getId, tagService::getDisplayName)));
        return "admin/tags/list";
    }

    @PostMapping
    public String create(Tag tag, @RequestParam(required = false) Long parentId, RedirectAttributes redirectAttributes) {
        tagService.createTag(tag, parentId);
        redirectAttributes.addFlashAttribute("message", new UiMessageDto("success", messageSource.getMessage("admin.tags.saved", null, LocaleContextHolder.getLocale())));
        return "redirect:/admin/tags";
    }

    @PutMapping("{id}")
    public String update(@PathVariable Long id, Tag tag, @RequestParam(required = false) Long parentId, RedirectAttributes redirectAttributes) {
        tagService.updateTag(id, tag, parentId);
        redirectAttributes.addFlashAttribute("message", new UiMessageDto("success", messageSource.getMessage("admin.tags.saved", null, LocaleContextHolder.getLocale())));
        return "redirect:/admin/tags";
    }


    @DeleteMapping("{id}")
    public String delete(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        tagService.deleteTag(id);
        redirectAttributes.addFlashAttribute("message", new UiMessageDto("info", messageSource.getMessage("admin.tags.deleted", null, LocaleContextHolder.getLocale())));
        return "redirect:/admin/tags";
    }
    @ExceptionHandler(IllegalArgumentException.class)
    public String invalidTag(IllegalArgumentException exception, RedirectAttributes redirectAttributes) {
        redirectAttributes.addFlashAttribute("message", new UiMessageDto("danger", messageSource.getMessage(exception.getMessage(), null, LocaleContextHolder.getLocale())));
        return "redirect:/admin/tags";
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public String tagInUse(RedirectAttributes redirectAttributes) {
        redirectAttributes.addFlashAttribute("message", new UiMessageDto("danger", messageSource.getMessage("admin.tags.error.used", null, LocaleContextHolder.getLocale())));
        return "redirect:/admin/tags";
    }

}
