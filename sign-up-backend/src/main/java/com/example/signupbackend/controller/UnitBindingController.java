package com.example.signupbackend.controller;

import com.example.signupbackend.entity.User;
import com.example.signupbackend.entity.UserUnitBinding;
import com.example.signupbackend.service.UnitBindingService;
import com.example.signupbackend.utils.AuthUserResolver;
import com.example.signupbackend.utils.Response;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/unit-binding")
public class UnitBindingController {
    @Autowired
    private UnitBindingService unitBindingService;

    @Autowired
    private AuthUserResolver authUserResolver;

    @GetMapping("/my")
    public Response<List<UserUnitBinding>> getMyBindings(@RequestHeader(value = "Authorization", required = false) String token) {
        User currentUser = authUserResolver.resolve(token);
        return Response.success(unitBindingService.findMyBindings(currentUser));
    }

    @PutMapping("/{id}/select")
    public Response<UserUnitBinding> select(@RequestHeader(value = "Authorization", required = false) String token,
                                            @PathVariable Long id) {
        User currentUser = authUserResolver.resolve(token);
        return Response.success(unitBindingService.select(id, currentUser));
    }

    @PutMapping("/{id}/unbind")
    public Response<?> unbind(@RequestHeader(value = "Authorization", required = false) String token,
                              @PathVariable Long id,
                              @RequestBody(required = false) Map<String, String> request) {
        User currentUser = authUserResolver.resolve(token);
        String reason = request == null ? null : request.get("reason");
        unitBindingService.unbind(id, reason, currentUser);
        return Response.success("解绑成功");
    }
}
