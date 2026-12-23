package com.example.signupbackend.sportsmeet;
import com.example.signupbackend.utils.*;
import org.springframework.web.bind.annotation.*;
import java.util.*;
@RestController
@RequestMapping("/sports-meet")
public class MeetUnitController {
 private final MeetService service; private final AuthUserResolver auth;
 public MeetUnitController(MeetService service,AuthUserResolver auth){this.service=service;this.auth=auth;}
 @GetMapping("/my") public Response<List<Map<String,Object>>> mine(@RequestHeader(value="Authorization",required=false)String token){return Response.success(service.mySubmissions(auth.resolve(token)));}
}
