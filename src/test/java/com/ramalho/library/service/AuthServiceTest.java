package com.ramalho.library.service;

import com.ramalho.library.database.model.EnumRoles;
import com.ramalho.library.database.model.UsersEntity;
import com.ramalho.library.database.repository.IUsersRepository;
import com.ramalho.library.dto.UsersRequestDTO;
import com.ramalho.library.exception.ConflictException;
import com.ramalho.library.exception.NotFoundException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private IUsersRepository usersRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private AuthService authService;

    private UsersEntity createUser(EnumRoles role) {
        return UsersEntity.builder()
                .id(1L)
                .nameUser("Test User")
                .email("test@example.com")
                .password("encoded-password")
                .roles(role)
                .build();
    }

    @Test
    void loadUserByUsername_whenUserExists_returnsUser() {
        UsersEntity user = createUser(EnumRoles.READER);
        when(usersRepository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));

        assertSame(user, authService.loadUserByUsername(user.getEmail()));
    }

    @Test
    void loadUserByUsername_whenUserDoesNotExist_throwsException() {
        when(usersRepository.findByEmail("missing@example.com")).thenReturn(Optional.empty());

        assertThrows(UsernameNotFoundException.class,
                () -> authService.loadUserByUsername("missing@example.com"));
    }

    @Test
    void registerUsers_encodesPasswordAndSavesReader() {
        UsersRequestDTO request = new UsersRequestDTO("Test User", "test@example.com", "password123");
        when(usersRepository.findByEmail(request.getEmail())).thenReturn(Optional.empty());
        when(passwordEncoder.encode(request.getPassword())).thenReturn("encoded-password");

        authService.registerUsers(request);

        ArgumentCaptor<UsersEntity> userCaptor = ArgumentCaptor.forClass(UsersEntity.class);
        verify(usersRepository).save(userCaptor.capture());
        UsersEntity savedUser = userCaptor.getValue();
        assertEquals(request.getNameUser(), savedUser.getNameUser());
        assertEquals(request.getEmail(), savedUser.getEmail());
        assertEquals("encoded-password", savedUser.getPassword());
        assertEquals(EnumRoles.READER, savedUser.getRoles());
    }

    @Test
    void registerUsers_whenEmailAlreadyExists_throwsConflictAndDoesNotSave() {
        UsersRequestDTO request = new UsersRequestDTO("Test User", "test@example.com", "password123");
        when(usersRepository.findByEmail(request.getEmail())).thenReturn(Optional.of(createUser(EnumRoles.READER)));

        assertThrows(ConflictException.class, () -> authService.registerUsers(request));

        verify(usersRepository, never()).save(any(UsersEntity.class));
        verifyNoInteractions(passwordEncoder);
    }

    @Test
    void switchingRoleLibrary_whenReader_changesRoleToLibrary() throws NotFoundException {
        UsersEntity user = createUser(EnumRoles.READER);
        when(usersRepository.findById(user.getId())).thenReturn(Optional.of(user));

        authService.switchingRoleLibrary(user.getId());

        assertEquals(EnumRoles.LIBRARY, user.getRoles());
    }

    @Test
    void switchingRoleLibrary_whenUserDoesNotExist_throwsNotFound() {
        when(usersRepository.findById(1L)).thenReturn(Optional.empty());

        assertThrows(NotFoundException.class, () -> authService.switchingRoleLibrary(1L));
    }

    @Test
    void switchingRoleLibrary_whenAlreadyLibrary_throwsConflict() {
        UsersEntity user = createUser(EnumRoles.LIBRARY);
        when(usersRepository.findById(user.getId())).thenReturn(Optional.of(user));

        assertThrows(ConflictException.class, () -> authService.switchingRoleLibrary(user.getId()));

        assertEquals(EnumRoles.LIBRARY, user.getRoles());
    }

    @Test
    void switchingRoleAdmin_whenLibrary_changesRoleToAdmin() throws NotFoundException {
        UsersEntity user = createUser(EnumRoles.LIBRARY);
        when(usersRepository.findById(user.getId())).thenReturn(Optional.of(user));

        authService.switchingRoleAdmin(user.getId());

        assertEquals(EnumRoles.ADMIN, user.getRoles());
    }

    @Test
    void switchingRoleAdmin_whenUserDoesNotExist_throwsNotFound() {
        when(usersRepository.findById(1L)).thenReturn(Optional.empty());

        assertThrows(NotFoundException.class, () -> authService.switchingRoleAdmin(1L));
    }

    @Test
    void switchingRoleAdmin_whenUserIsNotLibrary_throwsConflict() {
        UsersEntity user = createUser(EnumRoles.READER);
        when(usersRepository.findById(user.getId())).thenReturn(Optional.of(user));

        assertThrows(ConflictException.class, () -> authService.switchingRoleAdmin(user.getId()));

        assertEquals(EnumRoles.READER, user.getRoles());
    }
}
