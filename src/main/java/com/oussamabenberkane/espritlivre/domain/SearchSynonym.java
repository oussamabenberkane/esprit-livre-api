package com.oussamabenberkane.espritlivre.domain;

import jakarta.persistence.*;
import java.io.Serializable;
import java.time.Instant;

/**
 * A normalized search term that also searches {@code target} (e.g. "agata christi" → "agatha christie").
 */
@Entity
@Table(name = "search_synonym")
public class SearchSynonym implements Serializable {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "searchSynonymSequenceGenerator")
    @SequenceGenerator(name = "searchSynonymSequenceGenerator", sequenceName = "search_synonym_seq", allocationSize = 1)
    @Column(name = "id")
    private Long id;

    @Column(name = "term", nullable = false, unique = true, length = 255)
    private String term;

    @Column(name = "target", nullable = false, length = 255)
    private String target;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "created_by", length = 100)
    private String createdBy;

    public SearchSynonym() {}

    public SearchSynonym(String term, String target, Instant createdAt, String createdBy) {
        this.term = term;
        this.target = target;
        this.createdAt = createdAt;
        this.createdBy = createdBy;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getTerm() {
        return term;
    }

    public String getTarget() {
        return target;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof SearchSynonym)) return false;
        return id != null && id.equals(((SearchSynonym) o).id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
