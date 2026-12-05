package com.team5.auction.common.validation;

public class ValidationPatterns {

    public static final String ZIP_CODE = "^[0-9]{5}$";

    public static final String PHONE = "^01[016789]-\\d{3,4}-\\d{4}$";

    public static final String WITHDRAWN_NICKNAME = "^(?i)(?!withdrawn_).*$";
    public static final String WITHDRAWN_NICKNAME_MESSAGE = "withdrawn_으로 시작하는 닉네임은 사용할 수 없습니다.";

    private ValidationPatterns(){}
}
