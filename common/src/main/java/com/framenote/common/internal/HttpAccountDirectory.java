package com.framenote.common.internal;

import com.framenote.common.domain.NotFoundException;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** Adaptador HTTP de {@link AccountDirectory} sobre el servicio de identidad. */
@Component
public class HttpAccountDirectory implements AccountDirectory {
    private final InternalClient client;

    public HttpAccountDirectory(InternalClient client) {
        this.client = client;
    }

    @Override
    public Map<String, AccountSummary> byIds(Collection<String> ids) {
        List<String> distinct = ids.stream().filter(java.util.Objects::nonNull).distinct().toList();
        if (distinct.isEmpty()) return Map.of();
        List<AccountSummary> found = client.post("identidad", "/internal/accounts/lookup",
                Map.of("ids", distinct), AccountSummaryList.class);
        return found.stream().collect(Collectors.toMap(AccountSummary::id, Function.identity(), (a, b) -> a));
    }

    @Override
    public Optional<AccountSummary> byEmail(String email) {
        try {
            return Optional.ofNullable(client.post("identidad", "/internal/accounts/by-email",
                    Map.of("email", email), AccountSummary.class));
        } catch (NotFoundException missing) {
            return Optional.empty();
        }
    }

    /** Tipo concreto para que Jackson deserialice la lista. */
    static class AccountSummaryList extends java.util.ArrayList<AccountSummary> {}
}
