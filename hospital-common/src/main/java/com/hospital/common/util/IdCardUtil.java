package com.hospital.common.util;

/**
 * 18 位身份证校验（GB 11643 校验位算法）。
 */
public final class IdCardUtil {

    private static final int[] WEIGHTS = {7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2};
    private static final char[] CHECK_CODES = {'1', '0', 'X', '9', '8', '7', '6', '5', '4', '3', '2'};

    private IdCardUtil() {
    }

    public static boolean isValid(String idCard) {
        if (idCard == null || !idCard.matches("^\\d{17}[\\dXx]$")) {
            return false;
        }
        int sum = 0;
        for (int i = 0; i < 17; i++) {
            sum += (idCard.charAt(i) - '0') * WEIGHTS[i];
        }
        return Character.toUpperCase(idCard.charAt(17)) == CHECK_CODES[sum % 11];
    }
}
