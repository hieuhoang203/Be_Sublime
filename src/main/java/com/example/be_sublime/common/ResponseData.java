package com.example.be_sublime.common;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class ResponseData<T> {

    private Result result;

    private T data;

    @SuppressWarnings("unchecked")
    public static <T> ResponseData<T> createResponse(Map<Object, Object> mapData) {
        ResponseData<T> responseData = new ResponseData<>();
        responseData.setData((T) mapData.getOrDefault(Constant.RESPONSE_KEY.DATA, null));
        responseData.setResult((Result) mapData.getOrDefault(Constant.RESPONSE_KEY.RESULT, Result.errSystem()));
        return responseData;
    }

}
