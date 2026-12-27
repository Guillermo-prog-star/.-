package com.integrityfamily.common.initializer;

import com.integrityfamily.common.service.QuestionBankLoaderService;
import com.integrityfamily.domain.Role;
import com.integrityfamily.domain.User;
import com.integrityfamily.domain.repository.FamilyRepository;
import com.integrityfamily.domain.repository.MilestoneRepository;
import com.integrityfamily.domain.repository.QuestionRepository;
import com.integrityfamily.domain.repository.RoleRepository;
import com.integrityfamily.domain.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("MasterDataInitializer — Unit Tests")
class MasterDataInitializerTest {

    @Mock UserRepository userRepository;
    @Mock RoleRepository roleRepository;
    @Mock QuestionRepository questionRepository;
    @Mock MilestoneRepository milestoneRepository;
    @Mock FamilyRepository familyRepository;
    @Mock PasswordEncoder passwordEncoder;
    @Mock QuestionBankLoaderService questionBankLoaderService;

    @InjectMocks MasterDataInitializer initializer;

    private Role adminRole;

    @BeforeEach
    void setUp() {
        adminRole = Role.builder().name("ROLE_ADMIN").build();
        when(roleRepository.findByName("ROLE_ADMIN")).thenReturn(Optional.of(adminRole));
        when(roleRepository.findByName("ROLE_USER")).thenReturn(Optional.of(Role.builder().name("ROLE_USER").build()));
        when(roleRepository.findByName("ROLE_FAMILY_ADMIN")).thenReturn(Optional.of(Role.builder().name("ROLE_FAMILY_ADMIN").build()));
        when(roleRepository.findByName("ROLE_FAMILY_MEMBER")).thenReturn(Optional.of(Role.builder().name("ROLE_FAMILY_MEMBER").build()));
        when(questionRepository.count()).thenReturn(1500L);
        when(milestoneRepository.count()).thenReturn(10L);
        when(familyRepository.count()).thenReturn(1L);
        ReflectionTestUtils.setField(initializer, "adminEmail", "william@integrity.family");
    }

    @Test
    @DisplayName("no sobrescribe passwordHash cuando el admin ya existe")
    void existingAdminKeepsPassword() {
        ReflectionTestUtils.setField(initializer, "adminInitialPassword", "ignored-new-password");
        User existing = User.builder()
                .email("william@integrity.family")
                .fullName("William Lopez")
                .passwordHash("existing-bcrypt-hash")
                .enabled(true)
                .roles(new ArrayList<>(List.of(adminRole)))
                .build();
        when(userRepository.findByEmailIgnoreCase("william@integrity.family"))
                .thenReturn(Optional.of(existing));

        initializer.run();

        assertThat(existing.getPasswordHash()).isEqualTo("existing-bcrypt-hash");
        verify(passwordEncoder, never()).encode(any());
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    @DisplayName("agrega ROLE_ADMIN si falta en el usuario existente sin tocar su contraseña")
    void existingAdminAddsMissingRoleWithoutChangingPassword() {
        ReflectionTestUtils.setField(initializer, "adminInitialPassword", "ignored-new-password");
        User existing = User.builder()
                .email("william@integrity.family")
                .fullName("William Lopez")
                .passwordHash("existing-bcrypt-hash")
                .enabled(true)
                .roles(new ArrayList<>())
                .build();
        when(userRepository.findByEmailIgnoreCase("william@integrity.family"))
                .thenReturn(Optional.of(existing));

        initializer.run();

        assertThat(existing.getPasswordHash()).isEqualTo("existing-bcrypt-hash");
        assertThat(existing.getRoles()).extracting(Role::getName).containsExactly("ROLE_ADMIN");
        verify(passwordEncoder, never()).encode(any());
        verify(userRepository).save(existing);
    }

    @Test
    @DisplayName("omite creacion si el admin no existe y ADMIN_INITIAL_PASSWORD esta vacia")
    void missingAdminSkippedWhenInitialPasswordBlank() {
        ReflectionTestUtils.setField(initializer, "adminInitialPassword", "   ");
        when(userRepository.findByEmailIgnoreCase("william@integrity.family"))
                .thenReturn(Optional.empty());

        initializer.run();

        verify(passwordEncoder, never()).encode(any());
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    @DisplayName("crea el admin con la contraseña de entorno cuando no existe")
    void missingAdminCreatedWithConfiguredPassword() {
        ReflectionTestUtils.setField(initializer, "adminInitialPassword", "StrongInitialPass!2026");
        when(userRepository.findByEmailIgnoreCase("william@integrity.family"))
                .thenReturn(Optional.empty());
        when(passwordEncoder.encode("StrongInitialPass!2026")).thenReturn("encoded-strong-hash");

        initializer.run();

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        User created = captor.getValue();
        assertThat(created.getEmail()).isEqualTo("william@integrity.family");
        assertThat(created.getPasswordHash()).isEqualTo("encoded-strong-hash");
        assertThat(created.getRoles()).extracting(Role::getName).containsExactly("ROLE_ADMIN");
    }
}
