package com.oussamabenberkane.espritlivre.repository;

import com.oussamabenberkane.espritlivre.domain.SearchClick;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface SearchClickRepository extends JpaRepository<SearchClick, Long> {}
