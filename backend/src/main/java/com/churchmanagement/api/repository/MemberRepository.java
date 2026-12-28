package com.churchmanagement.api.repository;

import java.util.List;
import java.util.Optional;

import com.churchmanagement.api.domain.Member;
import com.churchmanagement.api.domain.Role;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MemberRepository extends JpaRepository<Member, Long> {

    long countByStatusIgnoreCaseAndApprovedTrue(String status);

    long countByRoleAndEnabledTrueAndApprovedTrue(Role role);

    Optional<Member> findByEmail(String email);

    // Older records may contain capitals, so sign-in lookups ignore case.
    Optional<Member> findFirstByEmailIgnoreCaseOrderByIdAsc(String email);

    Optional<Member> findByGoogleSubject(String googleSubject);

    Optional<Member> findByIdAndApprovedTrue(Long id);

    List<Member> findByApprovedTrue();

    List<Member> findByApprovedFalseOrderByIdAsc();

    List<Member> findByRoleAndEnabledTrueAndApprovedTrue(Role role);
}
