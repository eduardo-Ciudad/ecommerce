package com.eduardo.ecomerce.infra.google;

import java.util.Locale;

public record GoogleIdentity(String sub, String email, boolean emailVerified, String name) {

    static final int MAX_NAME_LENGTH = 100;

    public GoogleIdentity {
        if (sub == null || sub.isBlank()) {
            throw new IllegalArgumentException("sub é obrigatório");
        }
        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException("email é obrigatório");
        }
        email = email.trim().toLowerCase(Locale.ROOT);
        name = name == null || name.isBlank() ? null : name.trim();
    }

    public String nameForAccount() {
        String base = name != null ? name : localPartOfEmail();
        return base.length() > MAX_NAME_LENGTH ? base.substring(0, MAX_NAME_LENGTH).trim() : base;
    }

    private String localPartOfEmail() {
        int at = email.indexOf('@');
        return at > 0 ? email.substring(0, at) : email;
    }

    @Override
    public String toString() {
        return "GoogleIdentity[sub=***, email=" + email + ", emailVerified=" + emailVerified + "]";
    }
}
