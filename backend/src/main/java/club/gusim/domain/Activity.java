package club.gusim.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/** One club outing shown on the activity map and list. */
@Entity
@Table(name = "activities")
public class Activity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(nullable = false)
    public int generation;

    @Column(name = "activity_date", nullable = false)
    public LocalDate date;

    @Column(nullable = false, length = 100)
    public String place;

    @Column(nullable = false)
    public double latitude;

    @Column(nullable = false)
    public double longitude;

    public Activity() {}
}
