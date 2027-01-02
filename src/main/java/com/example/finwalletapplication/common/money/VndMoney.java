package com.example.finwalletapplication.common.money;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class VndMoney {
    public static final BigDecimal MAX_BALANCE = new BigDecimal("99999999999999999.00");

    private VndMoney() {
    }

    public static BigDecimal validateAndNormalize(BigDecimal value, boolean allowZero, String errorMessage) {
        if (value == null || value.signum() < 0 || (!allowZero && value.signum() == 0)
                || value.compareTo(MAX_BALANCE) > 0 || value.stripTrailingZeros().scale() > 0) {
            throw new IllegalArgumentException(errorMessage);
        }
        return value.setScale(2, RoundingMode.UNNECESSARY);
    }
}
