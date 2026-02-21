package pt.finances.management.mapper;

import pt.finances.management.dto.FinanceDTO;
import pt.finances.management.dto.RegisterRequestDTO;
import pt.finances.management.entity.Finance;

public class FinanceMapper {

    public static Finance dtoToEntity(RegisterRequestDTO registerRequestDTO) {
            return Finance.builder()
                    .type(registerRequestDTO.getType())
                    .paymentMethod(registerRequestDTO.getPaymentMethod())
                    .description(registerRequestDTO.getNote())
                    .amount(registerRequestDTO.getAmount())
                    .date(registerRequestDTO.getDate())
                    .build();
    }

    public static FinanceDTO entityToDTO(Finance finance) {
            return FinanceDTO.builder()
                    .type(finance.getType())
                    .paymentMethod(finance.getPaymentMethod())
                    .description(finance.getDescription())
                    .amount(finance.getAmount())
                    .date(finance.getDate())
                    .build();
    }
}
