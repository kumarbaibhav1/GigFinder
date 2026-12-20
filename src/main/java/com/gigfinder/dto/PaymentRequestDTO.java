package com.gigfinder.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class PaymentRequestDTO {
    
    @NotNull(message = "Job ID is required")
    private Long jobId;
    
    @NotNull(message = "Payment method is required")
    @Size(max = 50, message = "Payment method is too long")
    private String paymentMethod;
    
    @NotNull(message = "Amount is required")
    @Positive(message = "Amount must be positive")
    @Digits(integer = 8, fraction = 2, message = "Amount can have at most 8 digits and 2 decimals")
    private BigDecimal amount;
}
