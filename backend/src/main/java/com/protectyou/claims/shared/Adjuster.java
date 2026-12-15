package com.protectyou.claims.shared;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "adjuster")
public class Adjuster {
    @Id
    private UUID id;
    private String name;

    protected Adjuster() {
    }

    public Adjuster(UUID id, String name) {
        this.id = id;
        this.name = name;
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }
}
