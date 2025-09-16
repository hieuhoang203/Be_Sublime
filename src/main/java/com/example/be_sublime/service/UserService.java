package com.example.be_sublime.service;

import com.example.be_sublime.common.Constant;
import com.example.be_sublime.common.Message;
import com.example.be_sublime.common.Result;
import com.example.be_sublime.entity.User;
import com.example.be_sublime.repository.UserRepository;
import com.example.be_sublime.request.RegisterRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;

    private final String emailRegex = "^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$";

    private final String passwordRegex = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d).+$";

    public Map<Object, Object> validateUser(Map<Object, Object> map, RegisterRequest request) {
        Result result;
        if (request.getFirstName().isEmpty()){
            result = Result.formError(Message.FIRSTNAME_CANNOT_BE_BLANK.getCode(),  Message.FIRSTNAME_CANNOT_BE_BLANK.name());
            map.put(Constant.RESPONSE_KEY.RESULT,result);
            return map;
        }

        if (request.getLastName().isEmpty()){
            result = Result.formError(Message.FIRSTNAME_CANNOT_BE_BLANK.getCode(),  Message.FIRSTNAME_CANNOT_BE_BLANK.name());
            map.put(Constant.RESPONSE_KEY.RESULT,result);
            return map;
        }

        if (request.getEmail() == null){
            result = Result.formError(Message.EMAIL_CANNOT_BE_BLANK.getCode(),  Message.EMAIL_CANNOT_BE_BLANK.name());
            map.put(Constant.RESPONSE_KEY.RESULT,result);
            return map;
        }

        if (request.getPassword() == null){
            result = Result.formError(Message.PASSWORD_CANNOT_BE_BLANK.getCode(),  Message.PASSWORD_CANNOT_BE_BLANK.name());
            map.put(Constant.RESPONSE_KEY.RESULT,result);
            return map;
        }

        if (!request.getEmail().matches(emailRegex)){
            result = Result.formError(Message.INVALID_EMAIL_FORMAT.getCode(),  Message.INVALID_EMAIL_FORMAT.name());
            map.put(Constant.RESPONSE_KEY.RESULT,result);
            return map;
        }

        List<String> emailList = userRepository.findAllEmail();
        if (emailList.contains(request.getEmail())){
            result = Result.formError(Message.EMAIL_USER_EXIST.getCode(),  Message.EMAIL_USER_EXIST.name());
            map.put(Constant.RESPONSE_KEY.RESULT,result);
            return map;
        }

        if (!request.getPassword().matches(passwordRegex)){
            result = Result.formError(Message.INVALID_PASSWORD_FORMAT.getCode(),  Message.INVALID_PASSWORD_FORMAT.name());
            map.put(Constant.RESPONSE_KEY.RESULT,result);
            return map;
        }

        if (!request.getConfirmPassword().equals(request.getPassword())){
            result = Result.formError(Message.PASSWORDS_DO_NOT_MATCH.getCode(),  Message.PASSWORDS_DO_NOT_MATCH.name());
            map.put(Constant.RESPONSE_KEY.RESULT,result);
            return map;
        }
        return map;
    }

    public Map<Object,Object> registerUser(RegisterRequest request){
        Map<Object,Object> map = new HashMap<>();
        Result result = Result.OK();
        try {
            map = validateUser(map, request);
            if (!map.containsKey(Constant.RESPONSE_KEY.RESULT)) {
                return map;
            }

            String idUser = UUID.randomUUID().toString();

            User user = User.builder()
                    .id(idUser)
                    .firstName(request.getFirstName())
                    .lastName(request.getLastName())
                    .stageName(request.getStageName().isEmpty() ? request.getStageName() : null)
                    .email(request.getEmail())
                    .password(request.getPassword())
                    .role(request.getRole())
                    .status(request.getRole().equalsIgnoreCase("user") ? Constant.StatusUser.ACTIVE : Constant.StatusUser.PENDING)
                    .createdBy(idUser)
                    .createdDate(new Timestamp(System.currentTimeMillis()))
                    .build();
            userRepository.save(user);

            map.put(Constant.RESPONSE_KEY.DATA, user.getId());

        } catch (Exception e) {
            System.out.println("Lỗi khi thực hiện thêm mới người dùng ! {} " + e.getMessage());
            result = new Result(Message.CANNOT_ADD_NEW_USER.getCode(), false, Message.CANNOT_ADD_NEW_USER.getMessage());
            map.put(Constant.RESPONSE_KEY.DATA, request);
        }
        map.put(Constant.RESPONSE_KEY.RESULT, result);
        return map;
    }



}
