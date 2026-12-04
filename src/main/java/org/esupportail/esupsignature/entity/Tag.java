package org.esupportail.esupsignature.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

@Entity
@Table(indexes = @Index(name = "idx_tag_parent", columnList = "parent_tag_id"))
public class Tag {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "hibernate_sequence")
    @SequenceGenerator(name = "hibernate_sequence", allocationSize = 1)
    private Long id;

    private String name;

    private String color;

    @ManyToOne
    private Tag parentTag;

    @Column(nullable = false)
    private boolean availableForRequests;

    public boolean isAvailableForRequests() {
        return availableForRequests;
    }

    public void setAvailableForRequests(boolean availableForRequests) {
        this.availableForRequests = availableForRequests;
    }

    public Tag(String name, String color) {
        this.name = name;
        this.color = color;
    }

    public Tag() {

    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getColor() {
        return color;
    }

    @JsonIgnore
    public String getDisplayColor() {
        if (parentTag == null) {
            return color;
        }
        Set<Tag> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        visited.add(this);
        Tag current = parentTag;
        while (current.getParentTag() != null && visited.add(current)) {
            current = current.getParentTag();
        }
        return current.getColor();
    }

    public void setColor(String color) {
        this.color = color;
    }

    public Tag getParentTag() {
        return parentTag;
    }

    public void setParentTag(Tag parentTag) {
        this.parentTag = parentTag;
    }
}
