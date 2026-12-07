package com.oussamabenberkane.espritlivre.domain;

import jakarta.persistence.*;
import java.io.Serializable;
import java.time.Instant;

/**
 * A click on a book or pack from a search result list. Captured now, analysed in lot 2 (search → sales).
 */
@Entity
@Table(name = "search_click")
public class SearchClick implements Serializable {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "searchClickSequenceGenerator")
    @SequenceGenerator(name = "searchClickSequenceGenerator", sequenceName = "search_click_seq", allocationSize = 1)
    @Column(name = "id")
    private Long id;

    @Column(name = "normalized_term", nullable = false, length = 255)
    private String normalizedTerm;

    @Column(name = "book_id")
    private Long bookId;

    @Column(name = "pack_id")
    private Long packId;

    @Column(name = "position")
    private Integer position;

    @Column(name = "visitor_id", length = 64)
    private String visitorId;

    @Column(name = "user_login", length = 100)
    private String userLogin;

    @Column(name = "clicked_at", nullable = false)
    private Instant clickedAt;

    public SearchClick() {}

    public SearchClick(
        String normalizedTerm,
        Long bookId,
        Long packId,
        Integer position,
        String visitorId,
        String userLogin,
        Instant clickedAt
    ) {
        this.normalizedTerm = normalizedTerm;
        this.bookId = bookId;
        this.packId = packId;
        this.position = position;
        this.visitorId = visitorId;
        this.userLogin = userLogin;
        this.clickedAt = clickedAt;
    }

    public Long getId() {
        return id;
    }

    public String getNormalizedTerm() {
        return normalizedTerm;
    }

    public Long getBookId() {
        return bookId;
    }

    public Long getPackId() {
        return packId;
    }

    public Integer getPosition() {
        return position;
    }

    public String getVisitorId() {
        return visitorId;
    }

    public String getUserLogin() {
        return userLogin;
    }

    public Instant getClickedAt() {
        return clickedAt;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof SearchClick)) return false;
        return id != null && id.equals(((SearchClick) o).id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
