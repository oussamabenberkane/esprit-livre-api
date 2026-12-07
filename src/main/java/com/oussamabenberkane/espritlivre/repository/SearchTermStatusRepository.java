package com.oussamabenberkane.espritlivre.repository;

import com.oussamabenberkane.espritlivre.domain.SearchTermStatus;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface SearchTermStatusRepository extends JpaRepository<SearchTermStatus, String> {
    List<SearchTermStatus> findByNormalizedTermIn(Collection<String> terms);
}
