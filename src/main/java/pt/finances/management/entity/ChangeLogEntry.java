package pt.finances.management.entity;

import jakarta.persistence.Column;
import jakarta.persistence.ConstraintMode;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import pt.finances.management.enums.ChangeAction;
import pt.finances.management.enums.ChangeEntityType;

import java.time.Instant;

/**
 * One entry of an account's change history: who changed what, when, and how (#94). Never edited or deleted, and
 * without foreign keys, so an entry outlives the record (and even the user) it mentions.
 */
@Entity
@Table(name = "CHANGE_LOG")
@Getter
@Setter
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
public class ChangeLogEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** The account the change happened in, identified by its owner. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "USER_ID", nullable = false, foreignKey = @ForeignKey(ConstraintMode.NO_CONSTRAINT))
    private User accountOwner;

    /** The member who made the change. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ACTOR_USER_ID", nullable = false, foreignKey = @ForeignKey(ConstraintMode.NO_CONSTRAINT))
    private User actor;

    @Column(nullable = false)
    private Instant occurredAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private ChangeAction action;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private ChangeEntityType entityType;

    @Column(nullable = false)
    private Long entityId;

    @Column(length = 255)
    private String entityLabel;

    /** JSON list of {field, before, after}. */
    @Column(nullable = false, columnDefinition = "TEXT")
    private String changes;
}
