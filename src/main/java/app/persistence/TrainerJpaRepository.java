package app.persistence;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import app.persistence.entity.TrainerEntity;
import jakarta.persistence.LockModeType;

public interface TrainerJpaRepository extends JpaRepository<TrainerEntity, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from TrainerEntity t where t.id = :id")
    Optional<TrainerEntity> findByIdForUpdate(@Param("id") String id);

    @Query("""
            select t from TrainerEntity t
            left join fetch t.bookings b
            left join fetch b.client
            where t.id = :id
            """)
    Optional<TrainerEntity> findByIdWithBookings(@Param("id") String id);

    @Query("""
            select t from TrainerEntity t
            left join fetch t.bookings b
            left join fetch b.client
            order by t.name, t.id
            """)
    List<TrainerEntity> findAllWithBookings();

    @Query("""
            select t from TrainerEntity t
            left join fetch t.bookings b
            left join fetch b.client
            where lower(t.specialty) = lower(:specialty)
            order by t.name, t.id
            """)
    List<TrainerEntity> findAllBySpecialtyIgnoreCaseWithBookings(@Param("specialty") String specialty);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from TrainerEntity t where t.id = :id")
    int deleteByIdDirect(@Param("id") String id);
}