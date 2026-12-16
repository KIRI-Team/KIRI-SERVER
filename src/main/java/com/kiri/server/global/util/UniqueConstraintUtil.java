package com.kiri.server.global.util;

import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;
import org.springframework.dao.DataIntegrityViolationException;

public final class UniqueConstraintUtil {

    private UniqueConstraintUtil() {
    }

    // 지정한 이름의 제약 위반인지 확인 (다른 제약 위반은 false라 호출부에서 그대로 다시 던진다)
    public static boolean isViolated(DataIntegrityViolationException e, String constraintName) {
        if (!(e.getMostSpecificCause() instanceof PSQLException psqlException)) {
            return false;
        }
        ServerErrorMessage serverError = psqlException.getServerErrorMessage();
        return serverError != null && constraintName.equals(serverError.getConstraint());
    }
}
