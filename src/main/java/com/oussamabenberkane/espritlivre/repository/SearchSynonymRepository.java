package com.oussamabenberkane.espritlivre.repository;

import com.oussamabenberkane.espritlivre.domain.SearchSynonym;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface SearchSynonymRepository extends JpaRepository<SearchSynonym, Long> {
    Optional<SearchSynonym> findByTerm(String term);

    boolean existsByTerm(String term);

    boolean existsByTarget(String target);
}
