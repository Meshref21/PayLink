package com.paylink.account;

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
  public User.RegisterResponse register(@RequestBody UserRepository.RegisterRequest request) {
    User user =
        authService.register(
            request.fullName(), request.phoneNumber(), request.email(), request.password());
    return new User.RegisterResponse(
        user.getId(), user.getFullName(), user.getRole(), user.getVerificationLevel());
  }

  @PostMapping("/register/agent")
  @ResponseStatus(HttpStatus.CREATED)
  public User.RegisterResponse registerAgent(@RequestBody VerificationLevel.AgentRegisterRequest request) {
    Agent agent =
        authService.registerAgent(
            request.fullName(),
            request.phoneNumber(),
            request.email(),
            request.password(),
            request.agentCode());
    return new User.RegisterResponse(
        agent.getId(), agent.getFullName(), agent.getRole(), agent.getVerificationLevel());
  }

  @PostMapping("/login")
  public VerificationLevel.LoginResponse login(@RequestBody UserRepository.LoginRequest request) {
    AuthService.LoginResult result = authService.login(request.phoneNumber(), request.password());
    return new VerificationLevel.LoginResponse(
        result.token(),
        result.user().getId(),
        result.user().getRole(),
        result.user().getVerificationLevel());
  }
}
