package com.oussamabenberkane.espritlivre.repository;

import com.oussamabenberkane.espritlivre.domain.MarketingConsentEvent;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface MarketingConsentEventRepository extends JpaRepository<MarketingConsentEvent, Long> {
    List<MarketingConsentEvent> findAllByContactIdOrderByCreatedAtAsc(Long contactId);
}
