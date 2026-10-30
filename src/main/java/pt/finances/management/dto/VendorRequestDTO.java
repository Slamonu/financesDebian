package pt.finances.management.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class VendorRequestDTO {

    @NotBlank
    @Size(max = 255)
    private String name;

    @Size(max = 20)
    private String nif;

    @Size(max = 255)
    private String location;
}
