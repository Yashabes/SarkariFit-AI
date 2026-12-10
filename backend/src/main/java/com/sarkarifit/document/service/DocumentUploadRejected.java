package com.sarkarifit.document.service;

import com.sarkarifit.common.exception.ApiErrorCode;
import com.sarkarifit.common.exception.SarkariFitException;
import org.springframework.http.HttpStatus;

public class DocumentUploadRejected extends SarkariFitException {

    DocumentUploadRejected(HttpStatus status, ApiErrorCode code, String message) {
        super(status, code, message);
    }
}
