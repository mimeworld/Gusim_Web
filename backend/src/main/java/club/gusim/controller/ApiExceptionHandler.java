package club.gusim.controller;

import club.gusim.dto.Responses;
import org.apache.tomcat.util.http.fileupload.impl.FileCountLimitExceededException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.*;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice
public class ApiExceptionHandler {
  @ExceptionHandler(ResponseStatusException.class)
  public ResponseEntity<Responses.Error> status(ResponseStatusException e) {
    return ResponseEntity.status(e.getStatusCode())
        .body(
            new Responses.Error(
                "HTTP_" + e.getStatusCode().value(),
                e.getReason() == null ? "요청을 처리할 수 없습니다." : e.getReason()));
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  public ResponseEntity<Responses.Error> validation(MethodArgumentNotValidException e) {
    return ResponseEntity.badRequest()
        .body(new Responses.Error("VALIDATION_ERROR", "입력 형식과 필수 항목을 확인해주세요."));
  }

  /** Values of the wrong type, such as an impossible date, fail before validation runs. */
  @ExceptionHandler(HttpMessageNotReadableException.class)
  public ResponseEntity<Responses.Error> handleUnreadable(HttpMessageNotReadableException e) {
    return ResponseEntity.badRequest()
        .body(new Responses.Error("VALIDATION_ERROR", "입력 형식과 필수 항목을 확인해주세요."));
  }

  @ExceptionHandler(DataIntegrityViolationException.class)
  public ResponseEntity<Responses.Error> duplicate(DataIntegrityViolationException e) {
    return ResponseEntity.status(409).body(new Responses.Error("CONFLICT", "중복되거나 참조 중인 데이터입니다."));
  }

  /** Also covers MaxUploadSizeExceededException, which can wrap the part-count error. */
  @ExceptionHandler(MultipartException.class)
  public ResponseEntity<Responses.Error> handleMultipart(MultipartException e) {
    for (Throwable cause = e; cause != null; cause = cause.getCause())
      if (cause instanceof FileCountLimitExceededException)
        return ResponseEntity.status(413)
            .body(new Responses.Error("TOO_MANY_FILES", "한 번에 올릴 수 있는 사진 수를 초과했습니다."));
    if (!(e instanceof MaxUploadSizeExceededException))
      return ResponseEntity.badRequest()
          .body(new Responses.Error("INVALID_UPLOAD", "업로드 요청을 읽을 수 없습니다."));
    return ResponseEntity.status(413)
        .body(new Responses.Error("FILE_TOO_LARGE", "첨부 사진의 합계는 100MB 이하여야 합니다."));
  }
}
