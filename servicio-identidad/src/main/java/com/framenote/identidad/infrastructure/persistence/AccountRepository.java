package com.framenote.identidad.infrastructure.persistence;

import com.framenote.identidad.application.port.AccountStore;
import com.framenote.identidad.domain.Account;
import org.springframework.data.jpa.repository.JpaRepository;

/** Adaptador Spring Data del puerto AccountStore. */
public interface AccountRepository extends JpaRepository<Account, String>, AccountStore {
    java.util.Optional<Account> findByEmail(String email);
    java.util.Optional<Account> findByGoogleSubject(String googleSubject);
}
