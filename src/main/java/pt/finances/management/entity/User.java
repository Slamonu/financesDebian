package pt.finances.management.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import pt.finances.management.enums.ThemePreference;

import java.time.LocalDateTime;

@Entity
@Table(name = "USERS")
@Getter
@Setter
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String email;

    @Column(nullable = false)
    private String password;

    @Column(nullable = false, length = 50)
    private String role;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    @Column(nullable = false)
    private LocalDateTime updatedAt;

    @Column(nullable = false)
    private String name;

    /**
     * The owner of the shared account this User joined with an invite, or null when this User owns their account
     * (#94, INV-ACC-1). Loaded eagerly: almost every request needs the account to scope its data.
     */
    @ManyToOne
    @JoinColumn(name = "ACCOUNT_OWNER_ID")
    private User accountOwner;

    /** This User's own theme (#105, INV-ID-6); not shared with the other Members of the Account. */
    @Enumerated(EnumType.STRING)
    @Column(name = "THEME_PREFERENCE", nullable = false, length = 10)
    @Builder.Default
    private ThemePreference themePreference = ThemePreference.SYSTEM;

    /** The User whose id identifies this User's account: the account owner, which may be this User. */
    public User accountOwnerOrSelf() {
        return accountOwner == null ? this : accountOwner;
    }

    @PrePersist
    void prePersist() {
        LocalDateTime now = LocalDateTime.now();
        if (role == null || role.isBlank()) {
            role = "ROLE_USER";
        }
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void preUpdate() {
        updatedAt = LocalDateTime.now();
    }
}
