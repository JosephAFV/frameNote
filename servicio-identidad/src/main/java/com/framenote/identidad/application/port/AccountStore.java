package com.framenote.identidad.application.port;

import com.framenote.identidad.domain.Account;
import java.util.List;
import java.util.Optional;

public interface AccountStore {
    Optional<Account> findById(String id);
    Optional<Account> findByEmail(String email);
    Optional<Account> findByGoogleSubject(String googleSubject);
    List<Account> findAllById(Iterable<String> ids);
    <S extends Account> S save(S entity);
}
