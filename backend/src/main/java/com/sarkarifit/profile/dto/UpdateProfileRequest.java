package com.sarkarifit.profile.dto;

import com.sarkarifit.profile.entity.Gender;
import com.sarkarifit.profile.entity.ReservationCategory;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Partial update payload for {@code PATCH /api/v1/profile}. Null fields preserve existing values.
 */
public record UpdateProfileRequest(
        @Past(message = "Date of birth must be in the past")
        LocalDate dateOfBirth,

        Gender gender,

        ReservationCategory category,

        @Size(min = 2, max = 80, message = "Nationality must be between 2 and 80 characters")
        String nationality,

        @Size(min = 2, max = 100, message = "Domicile state must be between 2 and 100 characters")
        String domicileState,

        Boolean pwd,

        @Min(value = 0, message = "PwD benchmark percentage must be between 0 and 100")
        @Max(value = 100, message = "PwD benchmark percentage must be between 0 and 100")
        Integer pwdBenchmarkPercentage,

        Boolean exServiceman,

        @DecimalMin(value = "50.00", message = "Height must be at least 50 cm")
        @DecimalMax(value = "300.00", message = "Height must not exceed 300 cm")
        BigDecimal heightCm,

        @DecimalMin(value = "20.00", message = "Weight must be at least 20 kg")
        @DecimalMax(value = "500.00", message = "Weight must not exceed 500 kg")
        BigDecimal weightKg,

        @DecimalMin(value = "40.00", message = "Unexpanded chest must be at least 40 cm")
        @DecimalMax(value = "250.00", message = "Unexpanded chest must not exceed 250 cm")
        BigDecimal chestUnexpandedCm,

        @DecimalMin(value = "40.00", message = "Expanded chest must be at least 40 cm")
        @DecimalMax(value = "250.00", message = "Expanded chest must not exceed 250 cm")
        BigDecimal chestExpandedCm
) {}
