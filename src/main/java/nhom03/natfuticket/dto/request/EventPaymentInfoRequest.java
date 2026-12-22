package nhom03.natfuticket.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.annotation.JsonDeserialize;

public record EventPaymentInfoRequest(
        @NotBlank(message = "Vui lòng nhập tên ngân hàng.")
        @Size(max = 150, message = "Tên ngân hàng không được vượt quá 150 ký tự.")
        String bankName,

        @NotBlank(message = "Vui lòng nhập tên chủ tài khoản.")
        @Size(max = 150, message = "Tên chủ tài khoản không được vượt quá 150 ký tự.")
        String accountHolderName,

        @JsonDeserialize(using = AccountNumberDeserializer.class)
        @NotBlank(message = "Vui lòng nhập số tài khoản.")
        @Pattern(
                regexp = "^[0-9]{1,50}$",
                message = "Số tài khoản chỉ được chứa chữ số (0-9) và có độ dài từ 1 đến 50 ký tự."
        )
        String accountNumber
) {
    public static final class AccountNumberDeserializer extends ValueDeserializer<String> {
        @Override
        public String deserialize(JsonParser parser, DeserializationContext context) {
            if (!parser.hasToken(JsonToken.VALUE_STRING)) {
                return context.reportInputMismatch(String.class, "Số tài khoản phải là chuỗi chữ số.");
            }
            return parser.getString();
        }
    }

    @Override
    public String toString() {
        return "EventPaymentInfoRequest[bankName=" + bankName + ", accountHolderName=***, accountNumber=***]";
    }
}
