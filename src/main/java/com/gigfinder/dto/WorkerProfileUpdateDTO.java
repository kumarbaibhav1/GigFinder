package com.gigfinder.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;

/**
 * The fields a worker may change on their own profile. Verification status, rating,
 * identity numbers, ids and the owning user are not here, so a request can't set them.
 * Fields left out (null) are not changed.
 */
@Data
public class WorkerProfileUpdateDTO {

    @Size(max = 2000)
    private String skills;

    @Min(1) @Max(200)
    private Integer radiusKm;

    @Min(0) @Max(80)
    private Integer experienceYears;

    @Size(max = 1000)
    private String photoUrl;

    @DecimalMin("-90") @DecimalMax("90")
    private BigDecimal locationLat;

    @DecimalMin("-180") @DecimalMax("180")
    private BigDecimal locationLng;

    @Size(max = 1000)
    private String address;
}
