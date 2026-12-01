package com.ramalho.library.service;

import com.ramalho.library.database.model.*;
import com.ramalho.library.database.repository.ILateFeeRepository;
import com.ramalho.library.database.repository.IRentRepository;
import com.ramalho.library.database.repository.IUsersRepository;
import com.ramalho.library.dto.LateFeeResponseDTO;
import com.ramalho.library.exception.NotFoundException;
import com.ramalho.library.exception.UnprocessableEntityException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LateFeeServiceTest {

    @Mock
    private ILateFeeRepository lateFeeRepository;

    @Mock
    private IRentRepository rentRepository;

    @Mock
    private IUsersRepository usersRepository;

    @InjectMocks
    private LateFeeService lateFeeService;

    private UsersEntity createUser() {
        return UsersEntity.builder().id(1L).nameUser("Test User").email("test@example.com").build();
    }

    private RentEntity createRent(LocalDate dueDate) {
        return RentEntity.builder()
                .id(2L)
                .users(createUser())
                .books(BooksEntity.builder().id(3L).name("Test Book").build())
                .dueDate(dueDate)
                .statusRent(EnumStatusRent.OVERDUE)
                .build();
    }

    private LateFeeEntity createFine(RentEntity rent, EnumFineStatus status) {
        return LateFeeEntity.builder()
                .id(4L)
                .rent(rent)
                .fine(new BigDecimal("3.00"))
                .daysOverdue(2)
                .dateGenerated(LocalDate.now())
                .status(status)
                .build();
    }

    @Test
    void issueFine_whenRentIsOverdue_savesCalculatedFine() {
        RentEntity rent = createRent(LocalDate.now().minusDays(2));

        lateFeeService.issueFine(rent);

        ArgumentCaptor<LateFeeEntity> fineCaptor = ArgumentCaptor.forClass(LateFeeEntity.class);
        verify(lateFeeRepository).save(fineCaptor.capture());
        LateFeeEntity fine = fineCaptor.getValue();
        assertSame(rent, fine.getRent());
        assertEquals(new BigDecimal("3.00"), fine.getFine());
        assertEquals(2, fine.getDaysOverdue());
        assertEquals(LocalDate.now(), fine.getDateGenerated());
        assertNull(fine.getPaymentDay());
        assertEquals(EnumFineStatus.LATE, fine.getStatus());
    }

    @Test
    void issueFine_whenDueDateIsToday_doesNotSaveFine() {
        lateFeeService.issueFine(createRent(LocalDate.now()));

        verifyNoInteractions(lateFeeRepository);
    }

    @Test
    void payFine_whenFineIsUnpaid_marksFineAsPaid() throws NotFoundException {
        LateFeeEntity fine = createFine(createRent(LocalDate.now().minusDays(2)), EnumFineStatus.LATE);
        when(lateFeeRepository.findById(4L)).thenReturn(Optional.of(fine));

        LateFeeEntity paidFine = lateFeeService.payFine(4L);

        assertSame(fine, paidFine);
        assertEquals(EnumFineStatus.PAID, fine.getStatus());
        assertEquals(LocalDate.now(), fine.getPaymentDay());
    }

    @Test
    void payFine_whenFineDoesNotExist_throwsNotFound() {
        when(lateFeeRepository.findById(4L)).thenReturn(Optional.empty());

        assertThrows(NotFoundException.class, () -> lateFeeService.payFine(4L));
    }

    @Test
    void payFine_whenAlreadyPaid_throwsUnprocessableEntity() {
        LateFeeEntity fine = createFine(createRent(LocalDate.now().minusDays(2)), EnumFineStatus.PAID);
        when(lateFeeRepository.findById(4L)).thenReturn(Optional.of(fine));

        assertThrows(UnprocessableEntityException.class, () -> lateFeeService.payFine(4L));
    }

    @Test
    void viewFine_whenRentAndFineExist_returnsResponse() throws NotFoundException {
        UsersEntity user = createUser();
        RentEntity rent = createRent(LocalDate.now().minusDays(2));
        LateFeeEntity fine = createFine(rent, EnumFineStatus.LATE);
        when(usersRepository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        when(rentRepository.findByIdAndUsers(2L, user)).thenReturn(Optional.of(rent));
        when(lateFeeRepository.findByRentId(2L)).thenReturn(Optional.of(fine));

        LateFeeResponseDTO response = lateFeeService.viewFine(2L, user.getEmail());

        assertEquals(4L, response.getId());
        assertEquals("Test Book", response.getNameBook());
        assertEquals(new BigDecimal("3.00"), response.getFine());
        assertEquals(2, response.getDaysOverdue());
        assertEquals("STATUS_LATE", response.getStatus());
    }

    @Test
    void viewFine_whenUserDoesNotExist_throwsNotFound() {
        when(usersRepository.findByEmail("missing@example.com")).thenReturn(Optional.empty());

        assertThrows(NotFoundException.class, () -> lateFeeService.viewFine(2L, "missing@example.com"));
        verifyNoInteractions(rentRepository, lateFeeRepository);
    }

    @Test
    void viewFine_whenRentDoesNotBelongToUser_throwsNotFound() {
        UsersEntity user = createUser();
        when(usersRepository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        when(rentRepository.findByIdAndUsers(2L, user)).thenReturn(Optional.empty());

        assertThrows(NotFoundException.class, () -> lateFeeService.viewFine(2L, user.getEmail()));
        verifyNoInteractions(lateFeeRepository);
    }

    @Test
    void viewFine_whenFineDoesNotExist_throwsNotFound() {
        UsersEntity user = createUser();
        RentEntity rent = createRent(LocalDate.now().minusDays(2));
        when(usersRepository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        when(rentRepository.findByIdAndUsers(2L, user)).thenReturn(Optional.of(rent));
        when(lateFeeRepository.findByRentId(2L)).thenReturn(Optional.empty());

        assertThrows(NotFoundException.class, () -> lateFeeService.viewFine(2L, user.getEmail()));
    }

    @Test
    void getAll_returnsRepositoryFines() {
        List<LateFeeEntity> fines = List.of(createFine(createRent(LocalDate.now().minusDays(2)), EnumFineStatus.LATE));
        when(lateFeeRepository.findAll()).thenReturn(fines);

        assertSame(fines, lateFeeService.getAll());
    }
}
