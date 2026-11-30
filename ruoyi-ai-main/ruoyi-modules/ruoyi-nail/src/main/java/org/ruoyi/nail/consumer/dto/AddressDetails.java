package org.ruoyi.nail.consumer.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Domestic delivery only. Every field is encrypted together and bound to the address owner. */
public record AddressDetails(
    @NotBlank @Size(max = 40) String recipient,
    @NotBlank @Pattern(regexp = "1[3-9][0-9]{9}") String phone,
    @NotBlank @Size(max = 40) String province,
    @NotBlank @Size(max = 40) String city,
    @NotBlank @Size(max = 40) String district,
    @NotBlank @Size(max = 200) String street,
    @Pattern(regexp = "[0-9]{6}|") String postalCode) {
    @Override public String toString() { return "AddressDetails[redacted]"; }
}
