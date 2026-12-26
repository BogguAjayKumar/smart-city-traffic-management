package com.smartcity.traffic.exception;

/**
 * Thrown when a referenced intersection, road segment, incident, or dispatch cannot be found.
 */
public class ResourceNotFoundException extends RuntimeException {
    public ResourceNotFoundException(String message) {
        super(message);
    }
}
