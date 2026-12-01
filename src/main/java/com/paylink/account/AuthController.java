package com.paylink.account;

import com.paylink.dto.AgentRegisterRequest;
import com.paylink.dto.LoginRequest;
import com.paylink.dto.LoginResponse;
import com.paylink.dto.RegisterRequest;
import com.paylink.dto.RegisterResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Auth endpoints: register (FR-1) and login (Phase-1 decision). */
@RestController
@RequestMapping("/auth")
public class AuthController {

  private final AuthService authService;

  public AuthController(AuthService authService) {
    this.authService = authService;
  }

  @PostMapping("/register")
  @ResponseStatus(HttpStatus.CREATED)
  public RegisterResponse register(@RequestBody RegisterRequest request) {
    User user =
        authService.register(
            request.fullName(), request.phoneNumber(), request.email(), request.password());
    return new RegisterResponse(
        user.getId(), user.getFullName(), user.getRole(), user.getVerificationLevel());
  }

  @PostMapping("/register/agent")
  @ResponseStatus(HttpStatus.CREATED)
  public RegisterResponse registerAgent(@RequestBody AgentRegisterRequest request) {
    Agent agent =
        authService.registerAgent(
            request.fullName(),
            request.phoneNumber(),
            request.email(),
            request.password(),
            request.agentCode());
    return new RegisterResponse(
        agent.getId(), agent.getFullName(), agent.getRole(), agent.getVerificationLevel());
  }

  @PostMapping("/login")
  public LoginResponse login(@RequestBody LoginRequest request) {
    AuthService.LoginResult result = authService.login(request.phoneNumber(), request.password());
    return new LoginResponse(
        result.token(),
        result.user().getId(),
        result.user().getRole(),
        result.user().getVerificationLevel());
  }
}
