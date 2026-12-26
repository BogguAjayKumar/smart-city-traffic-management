package com.smartcity.traffic.exception;

/**
 * Thrown when no traversable path exists between origin and destination due to road closures.
 */
public class NoRouteAvailableException extends RuntimeException {
    public NoRouteAvailableException(String message) {
        super(message);
    }
}
