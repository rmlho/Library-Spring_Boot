package com.ramalho.library.database.repository;

import com.ramalho.library.database.model.*;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@ActiveProfiles("test")
class IRentRepositoryTest {

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private IRentRepository rentRepository;

    private UsersEntity createUser(String email) {
        UsersEntity user = UsersEntity.builder()
                .nameUser("Test User")
                .email(email)
                .password("password123")
                .roles(EnumRoles.READER)
                .build();
        entityManager.persist(user);
        return user;
    }

    private BooksEntity createBook(String name) {
        AuthorEntity author = AuthorEntity.builder()
                .name("Test Author")
                .birthday(LocalDate.of(1980, 1, 1))
                .build();
        entityManager.persist(author);

        PublisherEntity publisher = PublisherEntity.builder()
                .name("Test Publisher")
                .location("Test Location")
                .build();
        entityManager.persist(publisher);

        BooksEntity book = BooksEntity.builder()
                .name(name)
                .gender("Fiction")
                .quantity(3)
                .author(author)
                .edition("First")
                .publisher(publisher)
                .build();
        entityManager.persist(book);
        return book;
    }

    private RentEntity createRent(UsersEntity user, BooksEntity book, EnumStatusRent status,
                                  LocalDateTime orderDate) {
        RentEntity rent = RentEntity.builder()
                .users(user)
                .books(book)
                .orderDate(orderDate)
                .dueDate(orderDate.toLocalDate().plusDays(7))
                .statusRent(status)
                .build();
        entityManager.persist(rent);
        return rent;
    }

    @Test
    @DisplayName("Finds a rent by its user")
    void findByUsers() {
        UsersEntity user = createUser("reader@example.com");
        BooksEntity book = createBook("Test Book");
        RentEntity rent = createRent(user, book, EnumStatusRent.ACTIVE, LocalDateTime.now());
        entityManager.flush();
        entityManager.clear();

        var result = rentRepository.findByUsers(user);

        assertThat(result).isPresent();
        assertThat(result.get().getId()).isEqualTo(rent.getId());
    }

    @Test
    @DisplayName("Checks user, book, and requested rental statuses")
    void existsByUsersAndBooksAndStatusRentIn() {
        UsersEntity user = createUser("reader@example.com");
        BooksEntity book = createBook("Test Book");
        createRent(user, book, EnumStatusRent.OVERDUE, LocalDateTime.now());
        entityManager.flush();
        entityManager.clear();

        assertThat(rentRepository.existsByUsersAndBooksAndStatusRentIn(
                user, book, List.of(EnumStatusRent.ACTIVE, EnumStatusRent.OVERDUE))).isTrue();
        assertThat(rentRepository.existsByUsersAndBooksAndStatusRentIn(
                user, book, List.of(EnumStatusRent.RETURNED))).isFalse();
    }

    @Test
    @DisplayName("Finds a rent only when it belongs to the requested user")
    void findByIdAndUsers() {
        UsersEntity owner = createUser("owner@example.com");
        UsersEntity otherUser = createUser("other@example.com");
        BooksEntity book = createBook("Test Book");
        RentEntity rent = createRent(owner, book, EnumStatusRent.ACTIVE, LocalDateTime.now());
        entityManager.flush();
        entityManager.clear();

        assertThat(rentRepository.findByIdAndUsers(rent.getId(), owner)).isPresent();
        assertThat(rentRepository.findByIdAndUsers(rent.getId(), otherUser)).isEmpty();
    }

    @Test
    @DisplayName("Returns rentals filtered by status in a page")
    void findAllByStatusRent() {
        UsersEntity user = createUser("reader@example.com");
        BooksEntity book = createBook("Test Book");
        createRent(user, book, EnumStatusRent.OVERDUE, LocalDateTime.now());
        createRent(user, book, EnumStatusRent.RETURNED, LocalDateTime.now().plusMinutes(1));
        entityManager.flush();
        entityManager.clear();

        Page<RentEntity> result = rentRepository.findAllByStatusRent(
                EnumStatusRent.OVERDUE, PageRequest.of(0, 10));

        assertThat(result.getTotalElements()).isEqualTo(1);
        assertThat(result.getContent()).allMatch(rent -> rent.getStatusRent() == EnumStatusRent.OVERDUE);
    }

    @Test
    @DisplayName("Returns a user's rentals ordered by most recent first")
    void findAllByUsersOrderByOrderDateDesc() {
        UsersEntity user = createUser("reader@example.com");
        BooksEntity book = createBook("Test Book");
        RentEntity olderRent = createRent(user, book, EnumStatusRent.RETURNED,
                LocalDateTime.of(2025, 1, 1, 10, 0));
        RentEntity newerRent = createRent(user, book, EnumStatusRent.ACTIVE,
                LocalDateTime.of(2025, 1, 2, 10, 0));
        createRent(createUser("other@example.com"), book, EnumStatusRent.ACTIVE,
                LocalDateTime.of(2025, 1, 3, 10, 0));
        entityManager.flush();
        entityManager.clear();

        Page<RentEntity> result = rentRepository.findAllByUsersOrderByOrderDateDesc(
                user, PageRequest.of(0, 10));

        assertThat(result.getTotalElements()).isEqualTo(2);
        assertThat(result.getContent()).extracting(RentEntity::getId)
                .containsExactly(newerRent.getId(), olderRent.getId());
    }
}
