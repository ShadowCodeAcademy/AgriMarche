package cm.ngaoundere.ift533.agrimarche.domain;

import java.math.BigDecimal;
import java.time.Instant;

/** Paiement Mobile Money simule (MTN MoMo / Orange Money). */
public class Payment {

    private String provider;
    private String phone;
    private String status;
    private String reference;
    private BigDecimal amount;
    private Instant paidAt;

    public Payment() {
    }

    public Payment(String provider, String phone, String status, String reference, BigDecimal amount, Instant paidAt) {
        this.provider = provider;
        this.phone = phone;
        this.status = status;
        this.reference = reference;
        this.amount = amount;
        this.paidAt = paidAt;
    }

    public String getProvider() {
        return provider;
    }

    public void setProvider(String provider) {
        this.provider = provider;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getReference() {
        return reference;
    }

    public void setReference(String reference) {
        this.reference = reference;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }

    public Instant getPaidAt() {
        return paidAt;
    }

    public void setPaidAt(Instant paidAt) {
        this.paidAt = paidAt;
    }
}
