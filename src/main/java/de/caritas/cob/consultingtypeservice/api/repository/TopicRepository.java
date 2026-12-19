package de.caritas.cob.consultingtypeservice.api.repository;

import de.caritas.cob.consultingtypeservice.api.model.TopicEntity;
import de.caritas.cob.consultingtypeservice.api.model.TopicStatus;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface TopicRepository extends JpaRepository<TopicEntity, Long> {

  /** Search projection keeps icons, titles and other large fields out of the batch query. */
  record TenantTopicRow(
      Long tenantId,
      Long id,
      String name,
      String description,
      String internalIdentifier,
      TopicStatus status) {}

  List<TenantTopicRow> findByTenantIdInOrderByIdAsc(Collection<Long> tenantIds);

  @Query("select entity from TopicEntity as entity where entity.tenantId = :tenantId ")
  Collection<TopicEntity> findAllForTenant(Long tenantId);

  @Query("select entity from TopicEntity as entity where entity.status = 'ACTIVE'")
  Collection<TopicEntity> findAllActive();

  @Query(
      "select entity from TopicEntity as entity where entity.status = 'ACTIVE' and entity.tenantId = :tenantId")
  Collection<TopicEntity> findAllActiveForTenant(Long tenantId);

  @Query(
      "select entity from TopicEntity as entity where entity.id = :id and entity.tenantId = :tenantId ")
  Optional<TopicEntity> findByIdForTenant(Long id, Long tenantId);

  Optional<TopicEntity> findByName(String name);
}
