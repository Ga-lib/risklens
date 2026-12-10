package dev.galib.risklens.customer;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;

@Entity
@Table(name = "customers")
public class Customer extends PanacheEntityBase {

    @Id
    public String id;

    @Column(name = "full_name", nullable = false)
    public String fullName;

    @Column(name = "birth_year", nullable = false)
    public int birthYear;

    @Column(name = "home_country", nullable = false, length = 2)
    public String homeCountry;

    @Column(name = "created_at", nullable = false)
    public OffsetDateTime createdAt;

    public int ageIn(int year) {
        return year - birthYear;
    }
}
