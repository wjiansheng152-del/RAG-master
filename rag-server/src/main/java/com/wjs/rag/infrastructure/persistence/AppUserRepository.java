package com.wjs.rag.infrastructure.persistence;

import com.wjs.rag.domain.model.AppUserEntity;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AppUserRepository extends JpaRepository<AppUserEntity, Long> {

    Optional<AppUserEntity> findByTenant_IdAndUsername(Long tenantId, String username);
}
