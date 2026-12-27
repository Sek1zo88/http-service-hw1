package app.persistence;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import app.domain.BookingParticipants;
import app.persistence.entity.BookingEntity;
import app.persistence.entity.TrainerEntity;
import jakarta.persistence.LockModeType;

public interface BookingJpaRepository extends JpaRepository<BookingEntity, String> {
    // До захвата блокировок не загружаем сущности в контекст JPA.
    @Query("""
            select new app.domain.BookingParticipants(b.client.id, b.trainer.id)
            from BookingEntity b where b.id = :id
            """)
    Optional<BookingParticipants> findParticipants(@Param("id") String id);

    @Query("select b.trainer.id from BookingEntity b where b.client.id = :clientId")
    List<String> findTrainerIdsByClientId(@Param("clientId") String clientId);

    @Query("select b.client.id from BookingEntity b where b.trainer.id = :trainerId")
    List<String> findClientIdsByTrainerId(@Param("trainerId") String trainerId);

    @Query("""
            select b from BookingEntity b
            join fetch b.client
            join fetch b.trainer
            where b.id = :id
            """)
    Optional<BookingEntity> findByIdWithDetails(@Param("id") String id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from BookingEntity b where b.id = :id")
    Optional<BookingEntity> findByIdForUpdate(@Param("id") String id);

    @Query("""
            select b.client.name from BookingEntity b
            where b.trainer.id = :fromTrainerId
              and exists (
                  select 1 from BookingEntity targetBooking
                  where targetBooking.trainer.id = :toTrainerId
                    and targetBooking.client.id = b.client.id
              )
            order by b.client.name
            """)
    List<String> findConflictingClientNamesForTransfer(
            @Param("fromTrainerId") String fromTrainerId,
            @Param("toTrainerId") String toTrainerId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update BookingEntity b
            set b.trainer = :targetTrainer, b.version = b.version + 1
            where b.trainer.id = :fromTrainerId
            """)
    int reassignTrainer(
            @Param("fromTrainerId") String fromTrainerId,
            @Param("targetTrainer") TrainerEntity targetTrainer);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from BookingEntity b where b.id = :id")
    int deleteByIdDirect(@Param("id") String id);

    boolean existsByClientIdAndTrainerId(String clientId, String trainerId);

    long countByClientId(String clientId);

    long countByTrainerId(String trainerId);
}
