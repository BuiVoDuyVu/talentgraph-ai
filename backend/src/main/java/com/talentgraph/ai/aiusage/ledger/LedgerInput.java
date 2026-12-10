package com.talentgraph.ai.aiusage.ledger;

import java.util.regex.Pattern;

final class LedgerInput {

    private static final Pattern OPERATION_KEY = Pattern.compile(
        "[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}:[1-9][0-9]{0,9}"
    );
    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z0-9._:-]{1,200}");
    private static final int MAX_OPERATION_KEY_LENGTH = 47;
    private static final int ATTEMPT_START = 37;

    private LedgerInput() {}

    static boolean validOperationKey(String value) {
        if (
            value == null ||
            value.length() > MAX_OPERATION_KEY_LENGTH ||
            !OPERATION_KEY.matcher(value).matches()
        ) {
            return false;
        }
        return Long.parseLong(value.substring(ATTEMPT_START)) <= Integer.MAX_VALUE;
    }

    static boolean safeIdentifier(String value) {
        return value != null && IDENTIFIER.matcher(value).matches();
    }
}
