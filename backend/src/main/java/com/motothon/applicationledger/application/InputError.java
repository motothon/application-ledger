package com.motothon.applicationledger.application;

/**
 * ProblemDetail の errors 配列の1件。field は API の項目名（JSON 名またはヘッダー名）。
 */
public record InputError(String field, String message) {
}
