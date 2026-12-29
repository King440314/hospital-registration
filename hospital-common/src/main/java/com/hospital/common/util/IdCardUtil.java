package com.hospital.common.util;

import java.util.regex.Pattern;

/**
 * 18 位身份证校验（GB 11643 校验位算法）。
 */
public final class IdCardUtil {

    private static final Pattern ID_CARD_PATTERN = Pattern.compile("^\\d{17}[\\dXx]$");
    private static final int CHECK_INDEX = 17;
    private static final int[] WEIGHTS = {7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2};
    private static final char[] CHECK_CODES = {'1', '0', 'X', '9', '8', '7', '6', '5', '4', '3', '2'};

    private IdCardUtil() {
    }

    public static boolean isValid(String idCard) {
        if (idCard == null || !ID_CARD_PATTERN.matcher(idCard).matches()) {
            return false;
        }
        int sum = 0;
        for (int i = 0; i < CHECK_INDEX; i++) {
            sum += (idCard.charAt(i) - '0') * WEIGHTS[i];
        }
        return Character.toUpperCase(idCard.charAt(CHECK_INDEX)) == CHECK_CODES[sum % 11];
    }
}
