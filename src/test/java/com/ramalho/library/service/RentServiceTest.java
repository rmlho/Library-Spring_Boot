package com.ramalho.library.service;

import com.ramalho.library.database.model.*;
import com.ramalho.library.database.repository.IBooksRepository;
import com.ramalho.library.database.repository.IRentRepository;
import com.ramalho.library.database.repository.IUsersRepository;
import com.ramalho.library.dto.RentRequestEntityDTO;
import com.ramalho.library.dto.RentResponseDTO;
import com.ramalho.library.exception.NotFoundException;
import com.ramalho.library.exception.UnprocessableEntityException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RentServiceTest {

    @Mock
    private IRentRepository rentRepository;

    @Mock
    private IBooksRepository booksRepository;

    @Mock
    private IUsersRepository usersRepository;

    @Mock
    private LateFeeService lateFeeService;

    @InjectMocks
    private RentService rentService;

    private UsersEntity createUser() {
        return UsersEntity.builder().id(1L).nameUser("Test User").email("test@example.com").build();
    }

    private BooksEntity createBook(long id, String name, Integer quantity) {
        return BooksEntity.builder().id(id).name(name).quantity(quantity).build();
    }

    private RentEntity createRent(UsersEntity user, BooksEntity book, EnumStatusRent status, LocalDate dueDate) {
        return RentEntity.builder()
                .id(5L)
                .users(user)
                .books(book)
                .statusRent(status)
                .dueDate(dueDate)
                .build();
    }

    private RentRequestEntityDTO requestBook(String name) {
        return RentRequestEntityDTO.builder().nameBook(name).build();
    }

    @Test
    void rentRequest_whenAvailable_createsActiveRentAndDecrementsQuantity() throws NotFoundException {
        UsersEntity user = createUser();
        BooksEntity book = createBook(2L, "Test Book", 3);
        when(usersRepository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        when(booksRepository.findByName(book.getName())).thenReturn(Optional.of(book));
        when(rentRepository.existsByUsersAndBooksAndStatusRentIn(eq(user), eq(book), any()))
                .thenReturn(false);
        when(rentRepository.save(any(RentEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));

        RentEntity rent = rentService.rentRequest(user.getEmail(), requestBook(book.getName()));

        assertEquals(2, book.getQuantity());
        assertSame(user, rent.getUsers());
        assertSame(book, rent.getBooks());
        assertEquals(EnumStatusRent.ACTIVE, rent.getStatusRent());
        assertEquals(LocalDate.now().plusDays(7), rent.getDueDate());
        assertNotNull(rent.getOrderDate());
        verify(rentRepository).save(any(RentEntity.class));
    }

    @Test
    void rentRequest_whenUserDoesNotExist_throwsNotFound() {
        when(usersRepository.findByEmail("missing@example.com")).thenReturn(Optional.empty());

        assertThrows(NotFoundException.class,
                () -> rentService.rentRequest("missing@example.com", requestBook("Test Book")));
        verifyNoInteractions(booksRepository, rentRepository);
    }

    @Test
    void rentRequest_whenBookDoesNotExist_throwsNotFound() {
        UsersEntity user = createUser();
        when(usersRepository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        when(booksRepository.findByName("Missing Book")).thenReturn(Optional.empty());

        assertThrows(NotFoundException.class,
                () -> rentService.rentRequest(user.getEmail(), requestBook("Missing Book")));
        verifyNoInteractions(rentRepository);
    }

    @Test
    void rentRequest_whenBookIsOutOfStock_throwsUnprocessableEntity() {
        UsersEntity user = createUser();
        BooksEntity book = createBook(2L, "Test Book", 0);
        when(usersRepository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        when(booksRepository.findByName(book.getName())).thenReturn(Optional.of(book));

        assertThrows(UnprocessableEntityException.class,
                () -> rentService.rentRequest(user.getEmail(), requestBook(book.getName())));
        verify(rentRepository, never()).save(any(RentEntity.class));
    }

    @Test
    void rentRequest_whenBookAlreadyRented_throwsUnprocessableEntity() {
        UsersEntity user = createUser();
        BooksEntity book = createBook(2L, "Test Book", 1);
        when(usersRepository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        when(booksRepository.findByName(book.getName())).thenReturn(Optional.of(book));
        when(rentRepository.existsByUsersAndBooksAndStatusRentIn(eq(user), eq(book), any()))
                .thenReturn(true);

        assertThrows(UnprocessableEntityException.class,
                () -> rentService.rentRequest(user.getEmail(), requestBook(book.getName())));
        assertEquals(1, book.getQuantity());
        verify(rentRepository, never()).save(any(RentEntity.class));
    }

    @Test
    void bookReturn_whenBeforeDueDate_marksReturnedAndRestoresQuantity() throws NotFoundException {
        UsersEntity user = createUser();
        BooksEntity book = createBook(2L, "Test Book", 1);
        RentEntity rent = createRent(user, book, EnumStatusRent.ACTIVE, LocalDate.now().plusDays(1));
        when(usersRepository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        when(rentRepository.findByIdAndUsers(5L, user)).thenReturn(Optional.of(rent));

        RentResponseDTO response = rentService.bookReturn(5L, user.getEmail());

        assertEquals(EnumStatusRent.RETURNED, rent.getStatusRent());
        assertEquals(2, book.getQuantity());
        assertEquals(5L, response.getId());
        assertEquals("Test User", response.getNameUser());
        assertEquals("Test Book", response.getNameBook());
        assertEquals("STATUS_RETURNED", response.getStatusRent());
        verifyNoInteractions(lateFeeService);
    }

    @Test
    void bookReturn_whenOverdue_marksOverdueRestoresQuantityAndIssuesFine() {
        UsersEntity user = createUser();
        BooksEntity book = createBook(2L, "Test Book", 1);
        RentEntity rent = createRent(user, book, EnumStatusRent.ACTIVE, LocalDate.now().minusDays(1));
        when(usersRepository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        when(rentRepository.findByIdAndUsers(5L, user)).thenReturn(Optional.of(rent));

        assertThrows(UnprocessableEntityException.class, () -> rentService.bookReturn(5L, user.getEmail()));

        assertEquals(EnumStatusRent.OVERDUE, rent.getStatusRent());
        assertEquals(2, book.getQuantity());
        verify(lateFeeService).issueFine(rent);
    }

    @Test
    void bookReturn_whenRentIsNotActive_throwsUnprocessableEntity() {
        UsersEntity user = createUser();
        RentEntity rent = createRent(user, createBook(2L, "Test Book", 1),
                EnumStatusRent.RETURNED, LocalDate.now().plusDays(1));
        when(usersRepository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        when(rentRepository.findByIdAndUsers(5L, user)).thenReturn(Optional.of(rent));

        assertThrows(UnprocessableEntityException.class, () -> rentService.bookReturn(5L, user.getEmail()));
        verifyNoInteractions(lateFeeService);
    }

    @Test
    void bookReturn_whenUserOrRentDoesNotExist_throwsNotFound() {
        when(usersRepository.findByEmail("missing@example.com")).thenReturn(Optional.empty());
        assertThrows(NotFoundException.class, () -> rentService.bookReturn(5L, "missing@example.com"));

        UsersEntity user = createUser();
        when(usersRepository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        when(rentRepository.findByIdAndUsers(5L, user)).thenReturn(Optional.empty());
        assertThrows(NotFoundException.class, () -> rentService.bookReturn(5L, user.getEmail()));
    }

    @Test
    void listRentals_returnsRepositoryPage() {
        Pageable pageable = PageRequest.of(0, 10);
        Page<RentEntity> rents = new PageImpl<>(List.of(createRent(
                createUser(), createBook(2L, "Test Book", 1), EnumStatusRent.ACTIVE, LocalDate.now())));
        when(rentRepository.findAll(pageable)).thenReturn(rents);

        assertSame(rents, rentService.listRentals(pageable));
    }

    @Test
    void deleteRent_whenRentExists_deletesRent() throws NotFoundException {
        RentEntity rent = createRent(createUser(), createBook(2L, "Test Book", 1),
                EnumStatusRent.ACTIVE, LocalDate.now());
        when(rentRepository.findById(5L)).thenReturn(Optional.of(rent));

        rentService.deleteRent(5L);

        verify(rentRepository).delete(rent);
    }

    @Test
    void deleteRent_whenRentDoesNotExist_throwsNotFound() {
        when(rentRepository.findById(5L)).thenReturn(Optional.empty());

        assertThrows(NotFoundException.class, () -> rentService.deleteRent(5L));
    }

    @Test
    void listAllOverdue_queriesOverdueRentals() {
        Pageable pageable = PageRequest.of(0, 10);
        Page<RentEntity> rents = new PageImpl<>(List.of());
        when(rentRepository.findAllByStatusRent(EnumStatusRent.OVERDUE, pageable)).thenReturn(rents);

        assertSame(rents, rentService.listAllOverdue(pageable));
    }

    @Test
    void updateRent_whenChangingBook_updatesInventoryAndDueDate() throws NotFoundException {
        UsersEntity user = createUser();
        BooksEntity oldBook = createBook(2L, "Old Book", 0);
        BooksEntity newBook = createBook(3L, "New Book", 4);
        RentEntity rent = createRent(user, oldBook, EnumStatusRent.ACTIVE, LocalDate.now().plusDays(1));
        when(usersRepository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        when(rentRepository.findByIdAndUsers(5L, user)).thenReturn(Optional.of(rent));
        when(booksRepository.findByName(newBook.getName())).thenReturn(Optional.of(newBook));

        RentEntity updated = rentService.updateRent(5L, user.getEmail(), requestBook(newBook.getName()));

        assertSame(newBook, updated.getBooks());
        assertEquals(1, oldBook.getQuantity());
        assertEquals(3, newBook.getQuantity());
        assertEquals(LocalDate.now().plusDays(7), updated.getDueDate());
    }

    @Test
    void updateRent_whenSameBook_doesNotChangeQuantity() throws NotFoundException {
        UsersEntity user = createUser();
        BooksEntity book = createBook(2L, "Test Book", 1);
        RentEntity rent = createRent(user, book, EnumStatusRent.ACTIVE, LocalDate.now().plusDays(1));
        when(usersRepository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        when(rentRepository.findByIdAndUsers(5L, user)).thenReturn(Optional.of(rent));
        when(booksRepository.findByName(book.getName())).thenReturn(Optional.of(book));

        rentService.updateRent(5L, user.getEmail(), requestBook(book.getName()));

        assertEquals(1, book.getQuantity());
    }

    @Test
    void updateRent_whenReplacementBookIsOutOfStock_doesNotChangeInventory() {
        UsersEntity user = createUser();
        BooksEntity oldBook = createBook(2L, "Old Book", 0);
        BooksEntity newBook = createBook(3L, "New Book", 0);
        RentEntity rent = createRent(user, oldBook, EnumStatusRent.ACTIVE, LocalDate.now().plusDays(1));
        when(usersRepository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        when(rentRepository.findByIdAndUsers(5L, user)).thenReturn(Optional.of(rent));
        when(booksRepository.findByName(newBook.getName())).thenReturn(Optional.of(newBook));

        assertThrows(UnprocessableEntityException.class,
                () -> rentService.updateRent(5L, user.getEmail(), requestBook(newBook.getName())));

        assertSame(oldBook, rent.getBooks());
        assertEquals(0, oldBook.getQuantity());
        assertEquals(0, newBook.getQuantity());
    }

    @Test
    void updateRent_whenRentIsOverdue_marksOverdueAndIssuesFine() {
        UsersEntity user = createUser();
        RentEntity rent = createRent(user, createBook(2L, "Test Book", 1),
                EnumStatusRent.ACTIVE, LocalDate.now().minusDays(1));
        when(usersRepository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        when(rentRepository.findByIdAndUsers(5L, user)).thenReturn(Optional.of(rent));
        when(booksRepository.findByName("Test Book")).thenReturn(Optional.of(rent.getBooks()));

        assertThrows(UnprocessableEntityException.class,
                () -> rentService.updateRent(5L, user.getEmail(), requestBook("Test Book")));

        assertEquals(EnumStatusRent.OVERDUE, rent.getStatusRent());
        verify(lateFeeService).issueFine(rent);
    }

    @Test
    void updateRent_whenRentOrBookDoesNotExist_throwsNotFound() {
        UsersEntity user = createUser();
        when(usersRepository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        when(rentRepository.findByIdAndUsers(5L, user)).thenReturn(Optional.empty());
        assertThrows(NotFoundException.class,
                () -> rentService.updateRent(5L, user.getEmail(), requestBook("Test Book")));

        RentEntity rent = createRent(user, createBook(2L, "Old Book", 0),
                EnumStatusRent.ACTIVE, LocalDate.now().plusDays(1));
        when(rentRepository.findByIdAndUsers(5L, user)).thenReturn(Optional.of(rent));
        when(booksRepository.findByName("Missing Book")).thenReturn(Optional.empty());
        assertThrows(NotFoundException.class,
                () -> rentService.updateRent(5L, user.getEmail(), requestBook("Missing Book")));
    }

    @Test
    void findAllRentByUser_mapsRentPageToResponses() throws NotFoundException {
        UsersEntity user = createUser();
        RentEntity rent = createRent(user, createBook(2L, "Test Book", 1),
                EnumStatusRent.ACTIVE, LocalDate.now());
        Pageable pageable = PageRequest.of(0, 10);
        when(usersRepository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        when(rentRepository.findAllByUsersOrderByOrderDateDesc(user, pageable))
                .thenReturn(new PageImpl<>(List.of(rent)));

        Page<RentResponseDTO> response = rentService.findAllRentByUser(user.getEmail(), pageable);

        assertEquals(1, response.getTotalElements());
        assertEquals(5L, response.getContent().getFirst().getId());
        assertEquals("Test User", response.getContent().getFirst().getNameUser());
        assertEquals("Test Book", response.getContent().getFirst().getNameBook());
        assertEquals("STATUS_ACTIVE", response.getContent().getFirst().getStatusRent());
    }

    @Test
    void findAllRentByUser_whenUserDoesNotExist_throwsNotFound() {
        when(usersRepository.findByEmail("missing@example.com")).thenReturn(Optional.empty());

        assertThrows(NotFoundException.class,
                () -> rentService.findAllRentByUser("missing@example.com", PageRequest.of(0, 10)));
        verifyNoInteractions(rentRepository);
    }
}
