package app.persistence;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import app.domain.ClientType;
import app.persistence.entity.ClientEntity;
import jakarta.persistence.LockModeType;

public interface ClientJpaRepository extends JpaRepository<ClientEntity, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from ClientEntity c where c.id = :id")
    Optional<ClientEntity> findByIdForUpdate(@Param("id") String id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select c from ClientEntity c
            where exists (select 1 from BookingEntity b
                          where b.client = c and b.trainer.id = :trainerId)
            order by c.id
            """)
    List<ClientEntity> findByTrainerForUpdate(@Param("trainerId") String trainerId);

    @Query("""
            select c from ClientEntity c
            left join fetch c.bookings b
            left join fetch b.trainer
            where c.id = :id
            """)
    Optional<ClientEntity> findByIdWithBookings(@Param("id") String id);

    @Query("""
            select c from ClientEntity c
            left join fetch c.bookings b
            left join fetch b.trainer
            order by c.name, c.id
            """)
    List<ClientEntity> findAllWithBookings();

    @Query("""
            select c from ClientEntity c
            left join fetch c.bookings b
            left join fetch b.trainer
            where c.type = :type
            order by c.name, c.id
            """)
    List<ClientEntity> findAllByTypeWithBookings(@Param("type") ClientType type);

    @Query("""
            select c from ClientEntity c
            left join fetch c.bookings b left join fetch b.trainer
            where c.ownerId = :owner and (:type is null or c.type = :type)
            order by c.name, c.id
            """)
    List<ClientEntity> findOwned(@Param("owner") java.util.UUID owner, @Param("type") ClientType type);

    @Query("""
            select c from ClientEntity c
            left join fetch c.bookings b left join fetch b.trainer
            where c.ownerId is null order by c.name, c.id
            """)
    List<ClientEntity> findUnassigned();

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from ClientEntity c where c.id = :id")
    int deleteByIdDirect(@Param("id") String id);
}
