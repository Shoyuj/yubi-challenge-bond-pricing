package com.shoyuj.bond.pricing;

/**
 * Thrown when no valid yield exists within the search bracket for the requested bond price.
 */
public class NoSolutionException extends RuntimeException {
    public NoSolutionException(String message) {
        super(message);
    }
}
