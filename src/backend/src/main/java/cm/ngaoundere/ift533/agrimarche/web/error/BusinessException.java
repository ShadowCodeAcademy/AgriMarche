package cm.ngaoundere.ift533.agrimarche.web.error;

import org.springframework.http.HttpStatus;

/** Erreur metier renvoyee au client avec un code lisible. */
public class BusinessException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public BusinessException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }
}
