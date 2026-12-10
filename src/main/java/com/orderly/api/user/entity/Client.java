package com.orderly.api.user.entity;

import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@DiscriminatorValue("CLIENT")
@Getter
@Setter
@NoArgsConstructor
public class Client extends User {

    @Column(length = 40)
    private String phone;

    @Enumerated(EnumType.STRING)
    @Column(length = 30)
    private Region region;

    @Override
    public UserRole getRole() {
        return UserRole.CLIENT;
    }
}
