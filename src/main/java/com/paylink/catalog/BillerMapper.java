package com.paylink.catalog;

import com.paylink.catalog.dto.BillerResponse;
import com.paylink.catalog.dto.InputFieldResponse;
import com.paylink.catalog.dto.ServiceResponse;
import java.util.List;
import org.springframework.stereotype.Component;

/** Maps catalog entities to API response records. */
@Component
public class BillerMapper {

  /** Converts a {@link Biller} entity into a {@link BillerResponse}. */
  public BillerResponse toBillerResponse(Biller biller) {
    return new BillerResponse(
        biller.getId(), biller.getName(), biller.getCode(), biller.isActive());
  }

  /** Converts an {@link InputField} entity into an {@link InputFieldResponse}. */
  public InputFieldResponse toInputFieldResponse(InputField field) {
    return new InputFieldResponse(
        field.getId(),
        field.getName(),
        field.getType(),
        field.isRequired(),
        field.getValidationPattern());
  }

  /** Converts a {@link BillerService} and its fields into a {@link ServiceResponse}. */
  public ServiceResponse toServiceResponse(BillerService service, List<InputField> fields) {
    List<InputFieldResponse> fieldResponses =
        fields.stream().map(this::toInputFieldResponse).toList();
    return new ServiceResponse(
        service.getId(),
        service.getBiller().getId(),
        service.getType(),
        service.minMoney().amount(),
        service.maxMoney().amount(),
        service.isActive(),
        fieldResponses);
  }
}
