package tn.esprit.energyshare.monitoring.service;

public class DuplicateReadingException extends IllegalArgumentException {
    public DuplicateReadingException(String message) {
        super(message);
    }
}
