package com.protectyou.claims.claims;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "claimant")
public class Claimant {
    @Id
    private UUID id;
    private String name;
    private String contact;

    protected Claimant() {
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getContact() {
        return contact;
    }
}
