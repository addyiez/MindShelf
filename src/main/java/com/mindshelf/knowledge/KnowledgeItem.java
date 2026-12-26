package com.mindshelf.knowledge;

import com.mindshelf.auth.User;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.Objects;

// Represents a saved knowledge item belonging to a MindShelf user.
@Entity
@Table(
        name = "knowledge_items",
        indexes = {
                @Index(
                        name = "idx_knowledge_items_user_id",
                        columnList = "user_id"
                )
        }
)
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class KnowledgeItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // Defines the mandatory and immutable owner of a knowledge item.
    @Setter(AccessLevel.NONE)
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private User user;

    @Column(nullable = false, length = 500)
    private String title;

    @Column(length = 2048)
    private String sourceUrl;

    @Column(columnDefinition = "TEXT", nullable = false)
    private String content;

    @Column(columnDefinition = "TEXT")
    private String summary;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private KnowledgeItemStatus status =
            KnowledgeItemStatus.PENDING;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private KnowledgeIndexingStatus indexingStatus =
            KnowledgeIndexingStatus.PENDING;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    // Creates a knowledge item associated with its owner.
    public KnowledgeItem(
            User user,
            String title,
            String sourceUrl,
            String content
    ) {
        this.user = Objects.requireNonNull(
                user,
                "Knowledge item owner is required"
        );

        this.title = title;
        this.sourceUrl = sourceUrl;
        this.content = content;
    }

    // Initializes timestamps when a knowledge item is created.
    @PrePersist
    protected void onCreate() {

        Instant now = Instant.now();

        createdAt = now;
        updatedAt = now;
    }

    // Updates the modification timestamp before persistence.
    @PreUpdate
    protected void onUpdate() {

        updatedAt = Instant.now();
    }
}