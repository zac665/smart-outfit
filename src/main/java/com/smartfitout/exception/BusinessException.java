package com.smartfitout.exception;

import lombok.Getter;

@Getter
public class BusinessException extends RuntimeException{
    private final int code;
    private final String message;
    private final Object data;

    public BusinessException(String message){
        super(message);
        this.code = 400;
        this.message = message;
        this.data = null;
    }
}
