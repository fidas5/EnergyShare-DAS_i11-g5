package com.energyshare.household_service.repository;

import com.energyshare.household_service.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;


public interface UserRepository extends JpaRepository<User, Long> {
    boolean existsByEmail(String email);
    boolean existsByHouseholdId(Long householdId);
    Optional<User> findByKeycloakId(String keycloakId);

}
