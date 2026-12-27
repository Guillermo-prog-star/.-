package com.integrityfamily.domain.repository;

import com.integrityfamily.domain.FamilyMember;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;

@Repository
public interface MemberRepository extends JpaRepository<FamilyMember, Long> {
    List<FamilyMember> findByFamilyId(Long familyId);
    long countByFamilyId(Long familyId);
    Optional<FamilyMember> findByEmail(String email);
    Optional<FamilyMember> findByEmailIgnoreCase(String email);
    boolean existsByEmail(String email);

    List<FamilyMember> findByUserId(Long userId);
}
