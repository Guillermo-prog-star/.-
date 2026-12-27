package com.integrityfamily.privacy.service;

import com.integrityfamily.domain.FamilyMember;
import com.integrityfamily.domain.User;

import java.util.List;

/**
 * La persona autenticada y sus filas de miembro. Una cuenta ({@link User}) puede
 * figurar como miembro por {@code family_members.user_id} o por el mismo email.
 */
public record Participant(User user, List<FamilyMember> members) {

    public boolean isAdmin() {
        return user.getRoles() != null
                && user.getRoles().stream().anyMatch(r -> "ROLE_ADMIN".equals(r.getName()));
    }

    public List<Long> memberIds() {
        return members.stream().map(FamilyMember::getId).toList();
    }
}
