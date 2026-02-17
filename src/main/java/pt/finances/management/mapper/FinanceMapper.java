package pt.finances.management.mapper;

import pt.finances.management.exception.FinanceMapperException;
import pt.finances.management.dto.RegisterRequestDTO;
import pt.finances.management.entity.Finance;

public class FinanceMapper {

    public static Finance dtoToEntity(RegisterRequestDTO registerRequestDTO) throws FinanceMapperException {
        //TODO: PROPER LOGGING
        try{
            return Finance.builder()
                .type(registerRequestDTO.getType())
                .paymentMethod(registerRequestDTO.getPaymentMethod())
                .description(registerRequestDTO.getNote())
                .amount(registerRequestDTO.getAmount())
                .date(registerRequestDTO.getDate())
                .build();}
        catch(Exception e){
            throw new FinanceMapperException("Não foi possível mapear o DTO: " + e.getMessage(), e.getCause());
        }
    }
}
