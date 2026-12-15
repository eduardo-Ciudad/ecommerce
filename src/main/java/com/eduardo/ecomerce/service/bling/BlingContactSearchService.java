package com.eduardo.ecomerce.service.bling;

import com.eduardo.ecomerce.dto.output.order.BlingContactOutput;
import com.eduardo.ecomerce.infra.bling.BlingClient;
import com.eduardo.ecomerce.infra.bling.BlingIntegrationException;
import com.eduardo.ecomerce.infra.exception.ExternalServiceException;
import com.eduardo.ecomerce.service.BlingService;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Busca contatos já cadastrados no Bling para a venda no balcão (nome, celular ou CPF). */
@Slf4j
@Service
@RequiredArgsConstructor
public class BlingContactSearchService {

    static final int MIN_TERM_LENGTH = 3;
    static final int LIMIT = 10;
    private static final String ACTIVE = "A";
    private static final Pattern ONLY_NUMERIC_CHARS = Pattern.compile("^[\\d\\s().\\-/]+$");

    private final BlingClient blingClient;
    private final BlingService blingService;

    public List<BlingContactOutput> search(String term) {
        String normalized = normalize(term);
        if (normalized == null) {
            return List.of();
        }

        JsonNode response;
        try {
            response = blingService.callBling(token -> blingClient.searchContacts(token, normalized, LIMIT));
        } catch (BlingIntegrationException e) {
            log.warn("Falha ao buscar contatos no Bling: {}", e.getMessage());
            throw new ExternalServiceException("Não foi possível buscar clientes no Bling", e);
        }
        return toOutputs(response);
    }

    static String normalize(String term) {
        if (term == null) {
            return null;
        }
        String trimmed = term.trim();
        if (ONLY_NUMERIC_CHARS.matcher(trimmed).matches()) {
            trimmed = trimmed.replaceAll("\\D", "");
        }
        return trimmed.length() < MIN_TERM_LENGTH ? null : trimmed;
    }

    private static List<BlingContactOutput> toOutputs(JsonNode response) {
        JsonNode data = response == null ? null : response.path("data");
        if (data == null || !data.isArray()) {
            return List.of();
        }
        List<BlingContactOutput> contacts = new ArrayList<>();
        for (JsonNode contact : data) {
            JsonNode id = contact.path("id");
            if (!id.canConvertToLong() || id.asLong() == 0) {
                continue;
            }
            String situation = text(contact, "situacao");
            if (situation != null && !ACTIVE.equals(situation)) {
                continue;
            }
            String phone = text(contact, "celular");
            contacts.add(new BlingContactOutput(
                    id.asLong(),
                    text(contact, "nome"),
                    text(contact, "numeroDocumento"),
                    phone != null ? phone : text(contact, "telefone")));
        }
        return contacts;
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        if (value.isMissingNode() || value.isNull()) {
            return null;
        }
        String text = value.asText().trim();
        return text.isEmpty() ? null : text;
    }
}
