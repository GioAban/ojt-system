package com.iodev.practicum.security;

import org.springframework.security.core.userdetails.UsernameNotFoundException;

/**
 * Batch 24: walang account na may ganitong email kahit saan (user, director o student), hal. student na binura ng
 * "Reset data" ng semester. Iba sa account na umiiral pero hindi makaka-sign in (disabled, archived, not registered).
 */
public class AccountGoneException extends UsernameNotFoundException {
    public static final String CODE = "ACCOUNT_GONE";

    public AccountGoneException(String message) {
        super(message);
    }
}
