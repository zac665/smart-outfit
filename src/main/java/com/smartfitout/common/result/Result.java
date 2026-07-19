package com.smartfitout.common.result;

import lombok.Data;

@Data
public class Result<T>{
    private int code;//状态码
    private String message;//提示信息
    private T data;

    public static <T> Result<T> ok(T data){
        Result<T> r=new Result<>();
        r.setCode(200);
        r.setMessage("success");
        r.setData(data);
        return r;
    }

    public static <T> Result<T> ok(){
        return ok(null);
    }

    public static <T> Result<T> fail(String message){
        Result<T> r=new Result<>();
        r.setCode(500);
        r.setMessage(message);
        return r;
    }

    public static <T> Result<T> fail(int code,String message){
        Result<T> r=new Result<>();
        r.setCode(code);
        r.setMessage(message);
        return r;
    }
}
