package cm.ngaoundere.ift533.agrimarche.web.error;

import org.springframework.http.HttpStatus;

public class NotFoundException extends BusinessException {

    public NotFoundException(String message) {
        super(HttpStatus.NOT_FOUND, "INTROUVABLE", message);
    }
}
