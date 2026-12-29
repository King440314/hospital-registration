package com.hospital.common.util;

/**
 * 敏感信息脱敏：只用于展示，不用于存储。
 */
public final class MaskUtil {

    private static final int PHONE_MIN_LENGTH = 7;
    private static final int ID_CARD_LENGTH = 18;

    private MaskUtil() {
    }

    /** 13800138000 -> 138****8000 */
    public static String phone(String phone) {
        if (phone == null || phone.length() < PHONE_MIN_LENGTH) {
            return phone;
        }
        return phone.substring(0, 3) + "****" + phone.substring(phone.length() - 4);
    }

    /** 张三 -> 张* */
    public static String name(String name) {
        if (name == null || name.length() <= 1) {
            return name;
        }
        return name.charAt(0) + "*".repeat(name.length() - 1);
    }

    /** 110101199001011234 -> 110101********1234 */
    public static String idCard(String idCard) {
        if (idCard == null || idCard.length() != ID_CARD_LENGTH) {
            return idCard;
        }
        return idCard.substring(0, 6) + "********" + idCard.substring(14);
    }
}
