package devPilot.backend.exceptions;

import org.springframework.http.HttpStatus;

public class BudgetExceededException extends ApiException {
    public BudgetExceededException() {
        super(HttpStatus.TOO_MANY_REQUESTS,
                "Monthly limit reached. Questions and indexing will work again next month.");
    }
}
