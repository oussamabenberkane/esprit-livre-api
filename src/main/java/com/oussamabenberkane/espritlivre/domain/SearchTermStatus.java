package com.oussamabenberkane.espritlivre.domain;

import com.oussamabenberkane.espritlivre.domain.enumeration.SearchTermState;
import jakarta.persistence.*;
import java.io.Serializable;
import java.time.Instant;

/**
 * Admin triage state of a normalized search term (inbox of the "Recherches" page).
 */
@Entity
@Table(name = "search_term_status")
public class SearchTermStatus implements Serializable {

    private static final long serialVersionUID = 1L;

    @Id
    @Column(name = "normalized_term", length = 255)
    private String normalizedTerm;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private SearchTermState status;

    @Column(name = "note", columnDefinition = "text")
    private String note;

    @Column(name = "handled_at")
    private Instant handledAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "updated_by", length = 100)
    private String updatedBy;

    public SearchTermStatus() {}

    public SearchTermStatus(String normalizedTerm) {
        this.normalizedTerm = normalizedTerm;
        this.status = SearchTermState.NEW;
    }

    public String getNormalizedTerm() {
        return normalizedTerm;
    }

    public SearchTermState getStatus() {
        return status;
    }

    public void setStatus(SearchTermState status) {
        this.status = status;
    }

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
    }

    public Instant getHandledAt() {
        return handledAt;
    }

    public void setHandledAt(Instant handledAt) {
        this.handledAt = handledAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    public String getUpdatedBy() {
        return updatedBy;
    }

    public void setUpdatedBy(String updatedBy) {
        this.updatedBy = updatedBy;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof SearchTermStatus)) return false;
        return normalizedTerm != null && normalizedTerm.equals(((SearchTermStatus) o).normalizedTerm);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
