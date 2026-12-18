package com.paylink.account;

import com.paylink.exceptions.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Auth endpoints: register (FR-1) and login (Phase-1 decision). */
@RestController
@RequestMapping("/auth")
@Tag(name = "Accounts and Wallet")
public class AuthController {

  private final AuthService authService;

  public AuthController(AuthService authService) {
    this.authService = authService;
  }

  /** Registers a customer account and provisions its EGP wallet. */
  @PostMapping("/register")
  @ResponseStatus(HttpStatus.CREATED)
  @SecurityRequirements
  @Operation(
      summary = "Register a customer account",
      description =
          "Creates a customer account with BASIC verification level and an active EGP wallet.")
  @ApiResponses({
    @ApiResponse(
        responseCode = "201",
        description = "Customer registered",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = User.RegisterResponse.class))),
    @ApiResponse(
        responseCode = "400",
        description = "Invalid or malformed request body",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class))),
    @ApiResponse(
        responseCode = "409",
        description = "Phone number or email already exists",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class)))
  })
  public User.RegisterResponse register(@RequestBody RegisterRequest request) {
    User user =
        authService.register(
            request.fullName(), request.phoneNumber(), request.email(), request.password());
    return new User.RegisterResponse(
        user.getId(), user.getFullName(), user.getRole(), user.getVerificationLevel());
  }

  /** Registers an agent account and provisions its EGP wallet. */
  @PostMapping("/register/agent")
  @ResponseStatus(HttpStatus.CREATED)
  @SecurityRequirements
  @Operation(
      summary = "Register an agent account",
      description =
          "Creates an agent account with an agent code and an active EGP wallet.")
  @ApiResponses({
    @ApiResponse(
        responseCode = "201",
        description = "Agent registered",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = User.RegisterResponse.class))),
    @ApiResponse(
        responseCode = "400",
        description = "Invalid or malformed request body",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class))),
    @ApiResponse(
        responseCode = "409",
        description = "Phone number, email, or agentCode already exists",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class)))
  })
  public User.RegisterResponse registerAgent(@RequestBody AgentRegisterRequest request) {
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

  /** Authenticates any role by phone number and password and returns a signed JWT. */
  @PostMapping("/login")
  @SecurityRequirements
  @Operation(
      summary = "Log in with phone number and password",
      description = "Validates credentials and returns an HS256 JWT bearer token.")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Authenticated",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = LoginResponse.class))),
    @ApiResponse(
        responseCode = "400",
        description = "Malformed request body",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class))),
    @ApiResponse(
        responseCode = "401",
        description = "Unknown phone number or wrong password",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class)))
  })
  public LoginResponse login(@RequestBody LoginRequest request) {
    AuthService.LoginResult result = authService.login(request.phoneNumber(), request.password());
    return new LoginResponse(
        result.token(),
        result.user().getId(),
        result.user().getRole(),
        result.user().getVerificationLevel());
  }
}
