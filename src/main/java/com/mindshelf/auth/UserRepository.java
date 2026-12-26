package com.mindshelf.auth;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

// Provides database operations for registered MindShelf users.
public interface UserRepository extends JpaRepository<User, Long> {

    // Retrieves a user by their registered email address.
    Optional<User> findByEmail(String email);

    // Checks whether an email address is already registered.
    boolean existsByEmail(String email);

    // Locks a user while modifying their refresh token sessions.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT u
            FROM User u
            WHERE u.id = :userId
            """)
    Optional<User> findByIdForUpdate(
            @Param("userId") Long userId
    );
}