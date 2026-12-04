package com.acdiorr.buildpilot.repository;

import com.acdiorr.buildpilot.entity.Quotation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface QuotationRepository extends JpaRepository<Quotation, Long> {

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select q from Quotation q where q.project.id=:projectId")
    Optional<Quotation> findLockedByProjectId(@org.springframework.data.repository.query.Param("projectId") Long projectId);
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select q from Quotation q where q.id=:id")
    Optional<Quotation> findLockedById(@org.springframework.data.repository.query.Param("id") Long id);

    Optional<Quotation> findByProjectId(Long projectId);

    boolean existsByProjectId(Long projectId);
}

