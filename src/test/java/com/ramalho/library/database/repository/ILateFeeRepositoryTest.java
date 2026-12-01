package com.ramalho.library.database.repository;

import com.ramalho.library.database.model.*;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@ActiveProfiles("test")
class ILateFeeRepositoryTest {

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private ILateFeeRepository lateFeeRepository;

    private RentEntity createRent() {
        UsersEntity user = UsersEntity.builder()
                .nameUser("Test User")
                .email("reader@example.com")
                .password("password123")
                .roles(EnumRoles.READER)
                .build();
        entityManager.persist(user);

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
                .name("Test Book")
                .gender("Fiction")
                .quantity(3)
                .author(author)
                .edition("First")
                .publisher(publisher)
                .build();
        entityManager.persist(book);

        RentEntity rent = RentEntity.builder()
                .users(user)
                .books(book)
                .orderDate(LocalDateTime.now().minusDays(10))
                .dueDate(LocalDate.now().minusDays(3))
                .statusRent(EnumStatusRent.OVERDUE)
                .build();
        entityManager.persist(rent);
        return rent;
    }

    @Test
    @DisplayName("Finds a fine by its rental id")
    void findByRentId() {
        RentEntity rent = createRent();
        LateFeeEntity fine = LateFeeEntity.builder()
                .rent(rent)
                .fine(new BigDecimal("4.50"))
                .daysOverdue(3)
                .dateGenerated(LocalDate.now())
                .status(EnumFineStatus.LATE)
                .build();
        entityManager.persist(fine);
        entityManager.flush();
        entityManager.clear();

        var result = lateFeeRepository.findByRentId(rent.getId());

        assertThat(result).isPresent();
        assertThat(result.get().getFine()).isEqualByComparingTo("4.50");
        assertThat(result.get().getRent().getId()).isEqualTo(rent.getId());
    }

    @Test
    @DisplayName("Returns empty when the rental has no fine")
    void findByRentIdWhenFineDoesNotExist() {
        RentEntity rent = createRent();
        entityManager.flush();
        entityManager.clear();

        assertThat(lateFeeRepository.findByRentId(rent.getId())).isEmpty();
    }
}
