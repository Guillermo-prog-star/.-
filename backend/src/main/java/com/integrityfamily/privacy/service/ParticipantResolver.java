package com.integrityfamily.privacy.service;

import com.integrityfamily.common.exception.BusinessException;
import com.integrityfamily.domain.FamilyMember;
import com.integrityfamily.domain.User;
import com.integrityfamily.domain.repository.MemberRepository;
import com.integrityfamily.domain.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

/** Resuelve la persona a partir del email autenticado, nunca de un id enviado por el cliente. */
@Component
@RequiredArgsConstructor
public class ParticipantResolver {

    private final UserRepository userRepository;
    private final MemberRepository memberRepository;

    public Participant resolve(String email) {
        if (email == null || email.isBlank()) {
            throw new BusinessException("No autenticado.", "UNAUTHENTICATED", HttpStatus.UNAUTHORIZED);
        }
        User user = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new BusinessException("Cuenta no encontrada.", "PARTICIPANT_NOT_FOUND", HttpStatus.NOT_FOUND));

        Map<Long, FamilyMember> members = new LinkedHashMap<>();
        memberRepository.findByEmailIgnoreCase(email).ifPresent(m -> members.put(m.getId(), m));
        memberRepository.findByUserId(user.getId()).forEach(m -> members.putIfAbsent(m.getId(), m));
        return new Participant(user, new ArrayList<>(members.values()));
    }
}
