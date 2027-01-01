package club.gusim;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import club.gusim.domain.Photo;
import club.gusim.repository.PhotoRepository;
import club.gusim.service.PhotoBackfill;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import javax.imageio.ImageIO;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ContentDisposition;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/** The same authorization/data contract runs against both DAO implementations. */
abstract class ApiContract {
  @Autowired MockMvc mvc;
  @Autowired ObjectMapper mapper;
  @Autowired club.gusim.repository.MemberRepository members;
  @Autowired club.gusim.service.MemberService memberService;
  @Autowired PhotoRepository photoRows;
  @Autowired PhotoBackfill backfill;
  static final AtomicInteger numbers = new AtomicInteger(20261000);
  static final String PASSWORD = "test-password-123";
  static final Path UPLOADS;

  static {
    try {
      UPLOADS = Files.createTempDirectory("gusim-test-uploads");
    } catch (Exception e) {
      throw new RuntimeException(e);
    }
  }

  @DynamicPropertySource
  static void settings(DynamicPropertyRegistry registry) {
    registry.add("app.bootstrap.student-number", () -> "20260001");
    registry.add("app.bootstrap.password", () -> PASSWORD);
    registry.add("app.upload-dir", () -> UPLOADS.toString());
  }

  String json(Object data) throws Exception {
    return mapper.writeValueAsString(data);
  }

  MockHttpSession login(String number) throws Exception {
    return (MockHttpSession)
        mvc.perform(
                post("/api/auth/login")
                    .with(csrf())
                    .contentType("application/json")
                    .content(
                        json(
                            Map.of(
                                "studentNumber",
                                number,
                                "password",
                                number.equals("20260001") ? PASSWORD : "gusim1234"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.passwordHash").doesNotExist())
            .andExpect(jsonPath("$.sessionVersion").doesNotExist())
            .andReturn()
            .getRequest()
            .getSession();
  }

  JsonNode create(MockHttpSession admin, String role) throws Exception {
    String number = String.valueOf(numbers.incrementAndGet());
    var response =
        mvc.perform(
                post("/api/admin/members")
                    .session(admin)
                    .with(csrf())
                    .contentType("application/json")
                    .content(
                        json(
                            Map.of(
                                "name",
                                "테스트 부원",
                                "studentNumber",
                                number,
                                "password",
                                PASSWORD,
                                "role",
                                role))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.passwordHash").doesNotExist())
            .andReturn()
            .getResponse();
    return mapper.readTree(response.getContentAsString());
  }

  @Test
  void publicRegistrationRemovedAndPermissionsEnforced() throws Exception {
    mvc.perform(
            post("/api/auth/register").with(csrf()).contentType("application/json").content("{}"))
        .andExpect(status().isNotFound());
    mvc.perform(get("/api/admin/members")).andExpect(status().isUnauthorized());
    mvc.perform(get("/api/pages/ot")).andExpect(status().isUnauthorized());
    mvc.perform(post("/api/auth/login").contentType("application/json").content("{}"))
        .andExpect(status().isForbidden());
    var admin = login("20260001");
    var user = create(admin, "USER");
    var session = login(user.get("studentNumber").asText());
    mvc.perform(get("/api/admin/members").session(session)).andExpect(status().isForbidden());
    mvc.perform(
            post("/api/admin/members")
                .session(session)
                .with(csrf())
                .contentType("application/json")
                .content(
                    json(
                        Map.of(
                            "name",
                            "침입",
                            "studentNumber",
                            "99999999",
                            "password",
                            PASSWORD,
                            "role",
                            "ADMIN"))))
        .andExpect(status().isForbidden());
    mvc.perform(
            put("/api/admin/pages/ot")
                .session(session)
                .with(csrf())
                .contentType("application/json")
                .content(json(Map.of("title", "변경", "content", "불가"))))
        .andExpect(status().isForbidden());
    mvc.perform(
            post("/api/admin/officers")
                .session(session)
                .with(csrf())
                .contentType("application/json")
                .content(
                    json(
                        Map.of(
                            "memberId",
                            user.get("id").asLong(),
                            "position",
                            "회장",
                            "bio",
                            "",
                            "photo",
                            "",
                            "sortOrder",
                            0))))
        .andExpect(status().isForbidden());
    mvc.perform(get("/api/pages/ot").session(session)).andExpect(status().isOk());
    mvc.perform(
            post("/api/posts")
                .session(session)
                .with(csrf())
                .contentType("application/json")
                .content(json(Map.of("title", "일반 게시글", "content", "본문", "category", "BOARD"))))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.authorId").value(user.get("id").asLong()));
    mvc.perform(get("/api/posts?category=BOARD")).andExpect(status().isUnauthorized());
    mvc.perform(get("/api/posts")).andExpect(status().isOk());
  }

  @Test
  void promotionDeactivationAndAdminSelfProtection() throws Exception {
    var admin = login("20260001");
    var user = create(admin, "USER");
    String number = user.get("studentNumber").asText();
    long id = user.get("id").asLong();
    var oldSession = login(number);
    mvc.perform(
            put("/api/admin/members/" + id)
                .session(admin)
                .with(csrf())
                .contentType("application/json")
                .content(
                    json(
                        Map.of(
                            "name",
                            "추가 관리자",
                            "studentNumber",
                            number,
                            "role",
                            "ADMIN",
                            "active",
                            true))))
        .andExpect(status().isOk());
    mvc.perform(get("/api/me").session(oldSession)).andExpect(status().isUnauthorized());
    var promoted = login(number);
    mvc.perform(get("/api/admin/members").session(promoted)).andExpect(status().isOk());
    mvc.perform(
            put("/api/admin/members/" + id)
                .session(promoted)
                .with(csrf())
                .contentType("application/json")
                .content(
                    json(
                        Map.of(
                            "name",
                            "관리자",
                            "studentNumber",
                            number,
                            "role",
                            "USER",
                            "active",
                            true))))
        .andExpect(status().isConflict());
    mvc.perform(
            put("/api/admin/members/" + id)
                .session(admin)
                .with(csrf())
                .contentType("application/json")
                .content(
                    json(
                        Map.of(
                            "name",
                            "휴면 부원",
                            "studentNumber",
                            number,
                            "role",
                            "USER",
                            "active",
                            false))))
        .andExpect(status().isOk());
    mvc.perform(get("/api/me").session(promoted)).andExpect(status().isUnauthorized());
    mvc.perform(
            post("/api/auth/login")
                .with(csrf())
                .contentType("application/json")
                .content(json(Map.of("studentNumber", number, "password", PASSWORD))))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void duplicateValidationAndPasswordReset() throws Exception {
    var admin = login("20260001");
    var user = create(admin, "USER");
    String number = user.get("studentNumber").asText();
    var oldSession = login(number);
    mvc.perform(
            post("/api/admin/members")
                .session(admin)
                .with(csrf())
                .contentType("application/json")
                .content(
                    json(
                        Map.of(
                            "name",
                            "중복",
                            "studentNumber",
                            number,
                            "password",
                            PASSWORD,
                            "role",
                            "USER"))))
        .andExpect(status().isConflict());
    mvc.perform(
            post("/api/admin/members")
                .session(admin)
                .with(csrf())
                .contentType("application/json")
                .content("{}"))
        .andExpect(status().isBadRequest());
    mvc.perform(
            put("/api/admin/members/" + user.get("id").asLong() + "/password")
                .session(admin)
                .with(csrf())
                .contentType("application/json")
                .content(json(Map.of("password", "changed-password-456"))))
        .andExpect(status().isNoContent());
    mvc.perform(get("/api/me").session(oldSession)).andExpect(status().isUnauthorized());
    mvc.perform(
            post("/api/auth/login")
                .with(csrf())
                .contentType("application/json")
                .content(json(Map.of("studentNumber", number, "password", PASSWORD))))
        .andExpect(status().isUnauthorized());
    mvc.perform(
            post("/api/auth/login")
                .with(csrf())
                .contentType("application/json")
                .content(json(Map.of("studentNumber", number, "password", "changed-password-456"))))
        .andExpect(status().isOk());
  }

  @Test
  void editableOtAndOfficerPortrait() throws Exception {
    var admin = login("20260001");
    var candidate = create(admin, "USER");
    long memberId = candidate.get("id").asLong();
    var oldSession = login(candidate.get("studentNumber").asText());
    mvc.perform(
            put("/api/admin/pages/ot")
                .session(admin)
                .with(csrf())
                .contentType("application/json")
                .content(json(Map.of("title", "환영합니다", "content", "첫 줄\n둘째 줄"))))
        .andExpect(status().isOk());
    mvc.perform(get("/api/pages/ot").session(admin))
        .andExpect(jsonPath("$.title").value("환영합니다"))
        .andExpect(jsonPath("$.content").value("첫 줄\n둘째 줄"));
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    ImageIO.write(new BufferedImage(20, 20, BufferedImage.TYPE_INT_RGB), "png", bytes);
    var uploadResult =
        mvc.perform(
                multipart("/api/uploads")
                    .file(
                        new MockMultipartFile(
                            "file", "portrait.png", "image/png", bytes.toByteArray()))
                    .session(admin)
                    .with(csrf()))
            .andExpect(status().isCreated())
            .andReturn();
    String url =
        mapper.readTree(uploadResult.getResponse().getContentAsString()).get("url").asText();
    mvc.perform(get(url)).andExpect(status().isUnauthorized()); // Not used anywhere yet.
    mvc.perform(get(url).session(admin)).andExpect(status().isOk());
    var officerResult =
        mvc.perform(
                post("/api/admin/officers")
                    .session(admin)
                    .with(csrf())
                    .contentType("application/json")
                    .content(
                        json(
                            Map.of(
                                "memberId",
                                memberId,
                                "position",
                                "회장",
                                "bio",
                                "안녕하세요",
                                "photo",
                                url,
                                "sortOrder",
                                1))))
            .andExpect(status().isCreated())
            .andReturn();
    long id = mapper.readTree(officerResult.getResponse().getContentAsString()).get("id").asLong();
    mvc.perform(get(url)).andExpect(status().isOk());
    mvc.perform(get("/api/me").session(oldSession)).andExpect(status().isUnauthorized());
    var officerSession = login(candidate.get("studentNumber").asText());
    mvc.perform(get("/api/me").session(officerSession))
        .andExpect(jsonPath("$.role").value("ADMIN"))
        .andExpect(jsonPath("$.tags[0]").value("회장"))
        .andExpect(jsonPath("$.tags.length()").value(1));
    mvc.perform(get("/api/admin/members").session(officerSession)).andExpect(status().isOk());
    mvc.perform(
            post("/api/posts")
                .session(officerSession)
                .with(csrf())
                .contentType("application/json")
                .content(
                    json(
                        Map.of(
                            "title",
                            "크리틱 사진",
                            "content",
                            "촬영 의도",
                            "category",
                            "CRITIQUE",
                            "image",
                            url))))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.image").value(url))
        .andExpect(jsonPath("$.authorTags[0]").value("회장"));
    mvc.perform(
            post("/api/posts")
                .session(officerSession)
                .with(csrf())
                .contentType("application/json")
                .content(
                    json(Map.of("title", "사진 없는 크리틱", "content", "본문", "category", "CRITIQUE"))))
        .andExpect(status().isBadRequest());
    mvc.perform(
            put("/api/admin/officers/" + id)
                .session(admin)
                .with(csrf())
                .contentType("application/json")
                .content(
                    json(
                        Map.of(
                            "memberId",
                            memberId,
                            "position",
                            "부회장",
                            "bio",
                            "소개 수정",
                            "photo",
                            url,
                            "sortOrder",
                            2))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.photo").value(url));
    mvc.perform(get("/api/officers"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].name").value("테스트 부원"));
    mvc.perform(get("/api/me").session(officerSession))
        .andExpect(jsonPath("$.tags[0]").value("부회장"));
    mvc.perform(get("/api/posts?category=CRITIQUE").session(officerSession))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].image").value(url))
        .andExpect(jsonPath("$[0].authorTags[0]").value("부회장"));
    mvc.perform(delete("/api/admin/officers/" + id).session(admin).with(csrf()))
        .andExpect(status().isNoContent());
    mvc.perform(get("/api/officers")).andExpect(jsonPath("$.length()").value(0));
    mvc.perform(get("/api/me").session(officerSession))
        .andExpect(jsonPath("$.tags.length()").value(1))
        .andExpect(jsonPath("$.role").value("ADMIN"));
    mvc.perform(
            multipart("/api/uploads")
                .file(
                    new MockMultipartFile(
                        "file", "bad.jpg", "image/jpeg", "not-an-image".getBytes()))
                .session(admin)
                .with(csrf()))
        .andExpect(status().isBadRequest());
  }

  @Test
  void equipmentOwnershipAndRealCsrfHeader() throws Exception {
    var admin = login("20260001");
    var owner = create(admin, "USER");
    var other = create(admin, "USER");
    var ownerSession = login(owner.get("studentNumber").asText());
    var otherSession = login(other.get("studentNumber").asText());
    var result =
        mvc.perform(
                post("/api/me/equipment")
                    .session(ownerSession)
                    .with(csrf())
                    .contentType("application/json")
                    .content(json(Map.of("type", "카메라", "maker", "Sony", "model", "A7"))))
            .andExpect(status().isCreated())
            .andReturn();
    long id = mapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    mvc.perform(delete("/api/me/equipment/" + id).session(otherSession).with(csrf()))
        .andExpect(status().isNoContent());
    mvc.perform(get("/api/me").session(ownerSession))
        .andExpect(jsonPath("$.equipment.length()").value(1));
    mvc.perform(delete("/api/me/equipment/" + id).session(ownerSession).with(csrf()))
        .andExpect(status().isNoContent());
    mvc.perform(get("/api/me").session(ownerSession))
        .andExpect(jsonPath("$.equipment.length()").value(0));
    var tokenResult = mvc.perform(get("/api/csrf")).andExpect(status().isOk()).andReturn();
    var token = mapper.readTree(tokenResult.getResponse().getContentAsString());
    var session = (MockHttpSession) tokenResult.getRequest().getSession();
    mvc.perform(
            post("/api/auth/login")
                .session(session)
                .header(token.get("headerName").asText(), token.get("token").asText())
                .contentType("application/json")
                .content(json(Map.of("studentNumber", "20260001", "password", PASSWORD))))
        .andExpect(status().isOk());
    mvc.perform(post("/api/auth/logout").session(session).with(csrf()))
        .andExpect(status().isNoContent());
    mvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
  }

  @Test
  void staleProfileEditCannotRestoreDeactivatedAccount() throws Exception {
    var admin = login("20260001");
    var user = create(admin, "USER");
    long id = user.get("id").asLong();
    var stale = members.find(id).orElseThrow();
    mvc.perform(
            put("/api/admin/members/" + id)
                .session(admin)
                .with(csrf())
                .contentType("application/json")
                .content(
                    json(
                        Map.of(
                            "name",
                            "비활성 회원",
                            "studentNumber",
                            user.get("studentNumber").asText(),
                            "role",
                            "USER",
                            "active",
                            false))))
        .andExpect(status().isOk());
    memberService.update(stale, new club.gusim.dto.Requests.Profile("프로필 수정", "소개", ""));
    var stored = members.find(id).orElseThrow();
    assertFalse(stored.active);
    assertEquals(1, stored.sessionVersion);
    assertEquals(stale.passwordHash, stored.passwordHash);
  }

  @Test
  void officerAssignmentRequiresUniqueActiveMember() throws Exception {
    var admin = login("20260001");
    var user = create(admin, "USER");
    long memberId = user.get("id").asLong();
    var input =
        Map.of("memberId", memberId, "position", "총무", "bio", "", "photo", "", "sortOrder", 0);
    mvc.perform(
            post("/api/admin/officers")
                .session(admin)
                .with(csrf())
                .contentType("application/json")
                .content(
                    json(
                        Map.of(
                            "memberId",
                            999999999,
                            "position",
                            "총무",
                            "bio",
                            "",
                            "photo",
                            "",
                            "sortOrder",
                            0))))
        .andExpect(status().isNotFound());
    var result =
        mvc.perform(
                post("/api/admin/officers")
                    .session(admin)
                    .with(csrf())
                    .contentType("application/json")
                    .content(json(input)))
            .andExpect(status().isCreated())
            .andReturn();
    long officerId = mapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    mvc.perform(
            post("/api/admin/officers")
                .session(admin)
                .with(csrf())
                .contentType("application/json")
                .content(json(input)))
        .andExpect(status().isConflict());
    mvc.perform(
            put("/api/admin/members/" + memberId)
                .session(admin)
                .with(csrf())
                .contentType("application/json")
                .content(
                    json(
                        Map.of(
                            "name",
                            "테스트",
                            "studentNumber",
                            user.get("studentNumber").asText(),
                            "role",
                            "USER",
                            "active",
                            true))))
        .andExpect(status().isConflict());
    mvc.perform(delete("/api/admin/officers/" + officerId).session(admin).with(csrf()))
        .andExpect(status().isNoContent());
    mvc.perform(
            put("/api/admin/members/" + memberId)
                .session(admin)
                .with(csrf())
                .contentType("application/json")
                .content(
                    json(
                        Map.of(
                            "name",
                            "테스트",
                            "studentNumber",
                            user.get("studentNumber").asText(),
                            "role",
                            "USER",
                            "active",
                            false))))
        .andExpect(status().isOk());
    mvc.perform(
            post("/api/admin/officers")
                .session(admin)
                .with(csrf())
                .contentType("application/json")
                .content(json(input)))
        .andExpect(status().isConflict());
  }

  @Test
  void detailVisibilityAndOwnerDeletion() throws Exception {
    var admin = login("20260001");
    var first = create(admin, "USER");
    var second = create(admin, "USER");
    var owner = login(first.get("studentNumber").asText());
    var other = login(second.get("studentNumber").asText());
    var result =
        mvc.perform(
                post("/api/posts")
                    .session(owner)
                    .with(csrf())
                    .contentType("application/json")
                    .content(
                        json(Map.of("title", "내 게시글", "content", "전체 본문", "category", "BOARD"))))
            .andExpect(status().isCreated())
            .andReturn();
    long id = mapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    mvc.perform(get("/api/posts/" + id)).andExpect(status().isUnauthorized());
    mvc.perform(get("/api/posts/" + id).session(other))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content").value("전체 본문"));
    mvc.perform(delete("/api/posts/" + id).session(other).with(csrf()))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.message").value("본인이 작성한 글만 삭제할 수 있습니다."));
    mvc.perform(delete("/api/posts/" + id).session(admin).with(csrf()))
        .andExpect(status().isForbidden());
    mvc.perform(delete("/api/posts/" + id).session(owner).with(csrf()))
        .andExpect(status().isNoContent());
    mvc.perform(get("/api/posts/" + id).session(owner)).andExpect(status().isNotFound());
  }

  @Test
  void defaultPasswordAndOwnPasswordChange() throws Exception {
    var admin = login("20260001");
    var user = create(admin, "USER");
    String number = user.get("studentNumber").asText();
    var session = login(number);
    mvc.perform(get("/api/me").session(session)).andExpect(jsonPath("$.tags[0]").value("일반 회원"));
    mvc.perform(
            put("/api/me/password")
                .session(session)
                .with(csrf())
                .contentType("application/json")
                .content(json(Map.of("currentPassword", "wrong", "newPassword", "newpass1"))))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("현재 비밀번호가 일치하지 않습니다."));
    mvc.perform(
            put("/api/me/password")
                .session(session)
                .with(csrf())
                .contentType("application/json")
                .content(json(Map.of("currentPassword", "gusim1234", "newPassword", "short"))))
        .andExpect(status().isBadRequest());
    mvc.perform(
            put("/api/me/password")
                .session(session)
                .with(csrf())
                .contentType("application/json")
                .content(json(Map.of("currentPassword", "gusim1234", "newPassword", "newpass1"))))
        .andExpect(status().isNoContent());
    mvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
    mvc.perform(
            post("/api/auth/login")
                .with(csrf())
                .contentType("application/json")
                .content(json(Map.of("studentNumber", number, "password", "gusim1234"))))
        .andExpect(status().isUnauthorized());
    mvc.perform(
            post("/api/auth/login")
                .with(csrf())
                .contentType("application/json")
                .content(json(Map.of("studentNumber", number, "password", "newpass1"))))
        .andExpect(status().isOk());
  }

  @Test
  void equipmentDescriptionAndFiftyMegabyteLimit() throws Exception {
    var admin = login("20260001");
    mvc.perform(
            post("/api/me/equipment")
                .session(admin)
                .with(csrf())
                .contentType("application/json")
                .content(
                    json(
                        Map.of(
                            "type",
                            "카메라",
                            "maker",
                            "Canon",
                            "model",
                            "R6",
                            "description",
                            "출사용 바디"))))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.description").value("출사용 바디"));
    mvc.perform(get("/api/me").session(admin))
        .andExpect(jsonPath("$.equipment[?(@.description == '출사용 바디')]").isNotEmpty());
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    ImageIO.write(new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB), "png", bytes);
    MockMultipartFile boundary =
        new MockMultipartFile("file", "image.png", "image/png", bytes.toByteArray()) {
          @Override
          public long getSize() {
            return 50L * 1024 * 1024;
          }
        };
    mvc.perform(multipart("/api/uploads").file(boundary).session(admin).with(csrf()))
        .andExpect(status().isCreated());
    MockMultipartFile oversized =
        new MockMultipartFile("file", "image.png", "image/png", bytes.toByteArray()) {
          @Override
          public long getSize() {
            return 50L * 1024 * 1024 + 1;
          }
        };
    mvc.perform(multipart("/api/uploads").file(oversized).session(admin).with(csrf()))
        .andExpect(status().isBadRequest());
  }

  private MockMultipartFile imageFile(String name, long size) throws Exception {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    ImageIO.write(new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB), "png", bytes);
    return new MockMultipartFile("files", name, "image/png", bytes.toByteArray()) {
      @Override
      public long getSize() {
        return size;
      }
    };
  }

  private java.util.List<String> batch(
      MockHttpSession session, String category, MockMultipartFile... files) throws Exception {
    var request = multipart("/api/uploads/batch");
    request.param("category", category);
    for (var file : files) request.file(file);
    var result =
        mvc.perform(request.session(session).with(csrf()))
            .andExpect(status().isCreated())
            .andReturn();
    var urls = mapper.readTree(result.getResponse().getContentAsString()).get("urls");
    java.util.List<String> values = new java.util.ArrayList<>();
    urls.forEach(url -> values.add(url.asText()));
    return values;
  }

  @Test
  void multipleBoardImagesCategoriesAndDeletion() throws Exception {
    var admin = login("20260001");
    var images =
        batch(
            admin,
            "BOARD",
            imageFile("one.png", 100),
            imageFile("two.png", 200),
            imageFile("three.png", 300));
    var result =
        mvc.perform(
                post("/api/posts")
                    .session(admin)
                    .with(csrf())
                    .contentType("application/json")
                    .content(
                        json(
                            Map.of(
                                "title",
                                "여러 사진 정보",
                                "content",
                                "본문",
                                "category",
                                "BOARD",
                                "boardCategory",
                                "INFO",
                                "images",
                                images))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.images.length()").value(3))
            .andExpect(jsonPath("$.image").value(images.get(0)))
            .andReturn();
    long id = mapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    mvc.perform(get("/api/posts/" + id).session(admin))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.images[2]").value(images.get(2)))
        .andExpect(jsonPath("$.boardCategory").value("INFO"));
    mvc.perform(get("/api/posts?category=BOARD&boardCategory=INFO").session(admin))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[?(@.id == " + id + ")]").isNotEmpty());
    mvc.perform(get("/api/posts?category=BOARD&boardCategory=CHAT").session(admin))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[?(@.id == " + id + ")]").isEmpty());
    mvc.perform(get("/api/posts?category=BOARD&boardCategory=INVALID").session(admin))
        .andExpect(status().isBadRequest());
    mvc.perform(
            post("/api/posts")
                .session(admin)
                .with(csrf())
                .contentType("application/json")
                .content(
                    json(
                        Map.of(
                            "title",
                            "잘못된 분류",
                            "category",
                            "BOARD",
                            "boardCategory",
                            "OTHER",
                            "images",
                            images))))
        .andExpect(status().isBadRequest());
    mvc.perform(delete("/api/posts/" + id).session(admin).with(csrf()))
        .andExpect(status().isNoContent());
    mvc.perform(get("/api/posts/" + id).session(admin)).andExpect(status().isNotFound());
  }

  @Test
  void critiqueAndPhotoAcceptManyImages() throws Exception {
    var admin = login("20260001");
    var images = batch(admin, "CRITIQUE", imageFile("one.png", 100), imageFile("two.png", 100));
    mvc.perform(
            post("/api/posts")
                .session(admin)
                .with(csrf())
                .contentType("application/json")
                .content(json(Map.of("title", "비교 크리틱", "category", "CRITIQUE", "images", images))))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.images.length()").value(2));
    for (String category : java.util.List.of("CRITIQUE", "PHOTO")) {
      var many =
          batch(
              admin,
              category,
              imageFile("one.png", 100),
              imageFile("two.png", 100),
              imageFile("three.png", 100),
              imageFile("four.png", 100));
      mvc.perform(
              post("/api/posts")
                  .session(admin)
                  .with(csrf())
                  .contentType("application/json")
                  .content(json(Map.of("title", "여러 장", "category", category, "images", many))))
          .andExpect(status().isCreated())
          .andExpect(jsonPath("$.images.length()").value(4));
      mvc.perform(
              post("/api/posts")
                  .session(admin)
                  .with(csrf())
                  .contentType("application/json")
                  .content(
                      json(
                          Map.of(
                              "title", "사진 없음", "category", category, "images", java.util.List.of()))))
          .andExpect(status().isBadRequest());
    }
  }

  @Test
  void aggregateLimitIsValidatedAtUploadAndPostCreation() throws Exception {
    var admin = login("20260001");
    long fifty = 50L * 1024 * 1024;
    mvc.perform(
            multipart("/api/uploads/batch")
                .file(imageFile("one.png", fifty))
                .file(imageFile("two.png", fifty))
                .file(imageFile("three.png", 1))
                .param("category", "BOARD")
                .session(admin)
                .with(csrf()))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("첨부 사진의 합계는 100MB 이하여야 합니다."));
    var images = batch(admin, "BOARD", imageFile("one.png", fifty), imageFile("two.png", fifty));
    mvc.perform(
            post("/api/posts")
                .session(admin)
                .with(csrf())
                .contentType("application/json")
                .content(
                    json(
                        Map.of(
                            "title",
                            "정확히 100MB",
                            "category",
                            "BOARD",
                            "boardCategory",
                            "QUESTION",
                            "images",
                            images))))
        .andExpect(status().isCreated());
    var extra = batch(admin, "BOARD", imageFile("extra.png", 1));
    java.util.List<String> combined = new java.util.ArrayList<>(images);
    combined.addAll(extra);
    mvc.perform(
            post("/api/posts")
                .session(admin)
                .with(csrf())
                .contentType("application/json")
                .content(
                    json(Map.of("title", "합계 초과 우회", "category", "BOARD", "images", combined))))
        .andExpect(status().isBadRequest());
  }

  @Test
  void ownerCanEditWithoutChangingAuthorOrCreationDate() throws Exception {
    var admin = login("20260001");
    var user = create(admin, "USER");
    var other = create(admin, "USER");
    var owner = login(user.get("studentNumber").asText());
    var outsider = login(other.get("studentNumber").asText());
    var result =
        mvc.perform(
                post("/api/posts")
                    .session(owner)
                    .with(csrf())
                    .contentType("application/json")
                    .content(
                        json(Map.of("title", "원래 제목", "content", "원래 내용", "category", "BOARD"))))
            .andExpect(status().isCreated())
            .andReturn();
    var original = mapper.readTree(result.getResponse().getContentAsString());
    long id = original.get("id").asLong();
    assertEquals(0, java.time.Instant.parse(original.get("date").asText()).getNano() % 1000);
    mvc.perform(get("/api/posts/" + id).session(owner))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.date").value(original.get("date").asText()));
    String body =
        json(
            Map.of(
                "title",
                "수정 제목",
                "content",
                "수정 내용",
                "category",
                "BOARD",
                "boardCategory",
                "QUESTION",
                "images",
                java.util.List.of()));
    mvc.perform(
            put("/api/posts/" + id)
                .session(outsider)
                .with(csrf())
                .contentType("application/json")
                .content(body))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.message").value("본인이 작성한 글만 수정할 수 있습니다."));
    mvc.perform(
            put("/api/posts/" + id)
                .session(admin)
                .with(csrf())
                .contentType("application/json")
                .content(body))
        .andExpect(status().isForbidden());
    mvc.perform(
            put("/api/posts/" + id)
                .session(owner)
                .with(csrf())
                .contentType("application/json")
                .content(json(Map.of("title", "이동 시도", "category", "PHOTO"))))
        .andExpect(status().isBadRequest());
    mvc.perform(
            put("/api/posts/" + id)
                .session(owner)
                .with(csrf())
                .contentType("application/json")
                .content(body))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(id))
        .andExpect(jsonPath("$.title").value("수정 제목"))
        .andExpect(jsonPath("$.boardCategory").value("QUESTION"))
        .andExpect(jsonPath("$.authorId").value(user.get("id").asLong()))
        .andExpect(jsonPath("$.date").value(original.get("date").asText()));
    mvc.perform(get("/api/posts/" + id).session(owner))
        .andExpect(jsonPath("$.content").value("수정 내용"));
    mvc.perform(delete("/api/posts/" + id).session(owner).with(csrf()))
        .andExpect(status().isNoContent());
    mvc.perform(
            put("/api/posts/" + id)
                .session(owner)
                .with(csrf())
                .contentType("application/json")
                .content(body))
        .andExpect(status().isNotFound());
  }

  @Test
  void editRetainsRemovesAndAddsAttachmentsWithLimits() throws Exception {
    var admin = login("20260001");
    var images =
        batch(
            admin,
            "BOARD",
            imageFile("one.png", 100),
            imageFile("two.png", 200),
            imageFile("three.png", 300));
    var result =
        mvc.perform(
                post("/api/posts")
                    .session(admin)
                    .with(csrf())
                    .contentType("application/json")
                    .content(json(Map.of("title", "사진 글", "category", "BOARD", "images", images))))
            .andExpect(status().isCreated())
            .andReturn();
    long id = mapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    mvc.perform(get("/api/posts/" + id).session(admin))
        .andExpect(jsonPath("$.imageSizes[0]").value(100))
        .andExpect(jsonPath("$.imageSizes[2]").value(300));
    var extra = batch(admin, "BOARD", imageFile("new.png", 400));
    var updated = java.util.List.of(images.get(1), extra.get(0));
    mvc.perform(
            put("/api/posts/" + id)
                .session(admin)
                .with(csrf())
                .contentType("application/json")
                .content(
                    json(
                        Map.of(
                            "title",
                            "사진 교체",
                            "category",
                            "BOARD",
                            "boardCategory",
                            "INFO",
                            "images",
                            updated))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.images.length()").value(2))
        .andExpect(jsonPath("$.images[0]").value(images.get(1)))
        .andExpect(jsonPath("$.images[1]").value(extra.get(0)))
        .andExpect(jsonPath("$.imageSizes[1]").value(400));
    mvc.perform(get("/api/posts/" + id).session(admin))
        .andExpect(jsonPath("$.image").value(images.get(1)));
    var critique =
        mvc.perform(
                post("/api/posts")
                    .session(admin)
                    .with(csrf())
                    .contentType("application/json")
                    .content(
                        json(Map.of("title", "크리틱", "category", "CRITIQUE", "images", updated))))
            .andExpect(status().isCreated())
            .andReturn();
    long critiqueId =
        mapper.readTree(critique.getResponse().getContentAsString()).get("id").asLong();
    long fifty = 50L * 1024 * 1024;
    List<String> oversized =
        new ArrayList<>(
            batch(admin, "CRITIQUE", imageFile("big-1.png", fifty), imageFile("big-2.png", fifty)));
    oversized.add(images.get(0));
    mvc.perform(
            put("/api/posts/" + critiqueId)
                .session(admin)
                .with(csrf())
                .contentType("application/json")
                .content(
                    json(Map.of("title", "용량 초과", "category", "CRITIQUE", "images", oversized))))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("첨부 사진의 합계는 100MB 이하여야 합니다."));
    mvc.perform(
            put("/api/posts/" + critiqueId)
                .session(admin)
                .with(csrf())
                .contentType("application/json")
                .content(
                    json(
                        Map.of(
                            "title",
                            "사진 없음",
                            "category",
                            "CRITIQUE",
                            "images",
                            java.util.List.of()))))
        .andExpect(status().isBadRequest());
    mvc.perform(get("/api/posts/" + critiqueId).session(admin))
        .andExpect(jsonPath("$.title").value("크리틱"))
        .andExpect(jsonPath("$.images.length()").value(2));
    // Posts have no image-count cap, so an edit may also grow past two photos.
    mvc.perform(
            put("/api/posts/" + critiqueId)
                .session(admin)
                .with(csrf())
                .contentType("application/json")
                .content(json(Map.of("title", "세 장", "category", "CRITIQUE", "images", images))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.images.length()").value(3));
  }

  @Test
  void directoryGroupsOfficersAndSortsKoreanNames() throws Exception {
    var admin = login("20260001");
    var park = create(admin, "USER");
    var kim = create(admin, "ADMIN");
    var na = create(admin, "USER");
    java.util.Map<Long, String> names =
        Map.of(
            park.get("id").asLong(),
            "박소연",
            kim.get("id").asLong(),
            "김가영",
            na.get("id").asLong(),
            "나도현");
    for (var entry : names.entrySet()) {
      var member = members.find(entry.getKey()).orElseThrow();
      member.name = entry.getValue();
      members.save(member);
    }
    var officerResult =
        mvc.perform(
                post("/api/admin/officers")
                    .session(admin)
                    .with(csrf())
                    .contentType("application/json")
                    .content(
                        json(
                            Map.of(
                                "memberId",
                                na.get("id").asLong(),
                                "position",
                                "회장",
                                "bio",
                                "소개",
                                "photo",
                                "",
                                "sortOrder",
                                0))))
            .andExpect(status().isCreated())
            .andReturn();
    long officerId =
        mapper.readTree(officerResult.getResponse().getContentAsString()).get("id").asLong();
    mvc.perform(get("/api/members")).andExpect(status().isUnauthorized());
    var result =
        mvc.perform(get("/api/members").session(admin))
            .andExpect(status().isOk())
            .andExpect(
                jsonPath("$.officers[?(@.id == " + na.get("id").asLong() + ")].position")
                    .value(org.hamcrest.Matchers.hasItem("회장")))
            .andExpect(jsonPath("$.officers[*].studentNumber").isEmpty())
            .andExpect(jsonPath("$.members[*].role").isEmpty())
            .andReturn();
    var directory = mapper.readTree(result.getResponse().getContentAsString());
    java.util.List<String> ordered = new java.util.ArrayList<>();
    for (var member : directory.get("members"))
      if (names.containsKey(member.get("id").asLong())) ordered.add(member.get("name").asText());
    assertEquals(java.util.List.of("김가영", "박소연"), ordered); // A standalone ADMIN is not an officer.
    var inactive = members.find(park.get("id").asLong()).orElseThrow();
    inactive.active = false;
    members.save(inactive);
    mvc.perform(get("/api/members").session(admin))
        .andExpect(jsonPath("$.members[?(@.id == " + inactive.id + ")]").isEmpty());
    mvc.perform(get("/api/members/" + inactive.id).session(admin)).andExpect(status().isNotFound());
    mvc.perform(delete("/api/admin/officers/" + officerId).session(admin).with(csrf()))
        .andExpect(status().isNoContent());
  }

  @Test
  void memberProfileIsReadOnlyAndExcludesPrivateAccountData() throws Exception {
    var admin = login("20260001");
    var target = create(admin, "USER");
    var targetSession = login(target.get("studentNumber").asText());
    mvc.perform(get("/api/members/" + target.get("id").asLong()))
        .andExpect(status().isUnauthorized());
    mvc.perform(
            post("/api/me/equipment")
                .session(targetSession)
                .with(csrf())
                .contentType("application/json")
                .content(
                    json(
                        Map.of(
                            "type",
                            "카메라",
                            "maker",
                            "Canon",
                            "model",
                            "R6",
                            "description",
                            "장비 소개"))))
        .andExpect(status().isCreated());
    var images = batch(targetSession, "PHOTO", imageFile("profile-photo.png", 100));
    mvc.perform(
            post("/api/posts")
                .session(targetSession)
                .with(csrf())
                .contentType("application/json")
                .content(json(Map.of("title", "공유 사진", "category", "PHOTO", "images", images))))
        .andExpect(status().isCreated());
    mvc.perform(
            post("/api/posts")
                .session(targetSession)
                .with(csrf())
                .contentType("application/json")
                .content(json(Map.of("title", "회원 게시글", "category", "BOARD", "content", "본문"))))
        .andExpect(status().isCreated());
    mvc.perform(get("/api/members/" + target.get("id").asLong()).session(admin))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.studentNumber").doesNotExist())
        .andExpect(jsonPath("$.role").doesNotExist())
        .andExpect(jsonPath("$.passwordHash").doesNotExist())
        .andExpect(jsonPath("$.sessionVersion").doesNotExist())
        .andExpect(jsonPath("$.equipment[0].description").value("장비 소개"))
        .andExpect(jsonPath("$.photos.length()").value(1))
        .andExpect(jsonPath("$.photos[0].title").value("공유 사진"));
    mvc.perform(
            put("/api/members/" + target.get("id").asLong())
                .session(admin)
                .with(csrf())
                .contentType("application/json")
                .content("{}"))
        .andExpect(status().isMethodNotAllowed());
  }

  @Test
  void postAuthorsUseCurrentNameAndProfilePhoto() throws Exception {
    var admin = login("20260001");
    var user = create(admin, "USER");
    var session = login(user.get("studentNumber").asText());
    var images = batch(session, "PHOTO", imageFile("author.png", 100));
    var result =
        mvc.perform(
                post("/api/posts")
                    .session(session)
                    .with(csrf())
                    .contentType("application/json")
                    .content(
                        json(Map.of("title", "작성자 확인", "category", "PHOTO", "images", images))))
            .andExpect(status().isCreated())
            .andReturn();
    long id = mapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    mvc.perform(
            put("/api/me")
                .session(session)
                .with(csrf())
                .contentType("application/json")
                .content(json(Map.of("name", "변경된 이름", "bio", "소개", "avatar", images.get(0)))))
        .andExpect(status().isOk());
    mvc.perform(get("/api/posts/" + id))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.author").value("변경된 이름"))
        .andExpect(jsonPath("$.authorAvatar").value(images.get(0)));
    mvc.perform(get("/api/posts"))
        .andExpect(status().isOk())
        .andExpect(
            jsonPath("$[?(@.id == " + id + ")].authorAvatar")
                .value(org.hamcrest.Matchers.hasItem(images.get(0))));
  }

  private MockMultipartFile createJpeg(String name, byte[] bytes) {
    return new MockMultipartFile("files", name, "image/jpeg", bytes);
  }

  private long createPost(MockHttpSession session, String category, List<String> images)
      throws Exception {
    var result =
        mvc.perform(
                post("/api/posts")
                    .session(session)
                    .with(csrf())
                    .contentType("application/json")
                    .content(
                        json(Map.of("title", "사진 관리", "category", category, "images", images))))
            .andExpect(status().isCreated())
            .andReturn();
    return mapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
  }

  private Photo findRow(String url) {
    return photoRows.findByUrls(List.of(url)).get(url);
  }

  private Path getStoredPath(String url) {
    return UPLOADS.resolve(url.substring("/uploads/".length()));
  }

  @Test
  void uploadStoresUprightPhotoWithExifButWithoutLocation() throws Exception {
    var admin = login("20260001");
    byte[] camera = ExifJpeg.createWithExif(40, 20, ExifJpeg.createTiff(6, "A".repeat(150)));
    var urls =
        batch(
            admin,
            "BOARD",
            createJpeg("C:\\사진\\출사.jpg", camera),
            createJpeg("plain.jpg", ExifJpeg.createPlain(40, 20)));
    var saved = ImageIO.read(getStoredPath(urls.get(0)).toFile());
    assertEquals(20, saved.getWidth());
    assertEquals(40, saved.getHeight());
    var top = new Color(saved.getRGB(10, 5));
    var bottom = new Color(saved.getRGB(10, 35));
    assertTrue(top.getRed() > 200 && top.getBlue() < 60, "left side must become the top");
    assertTrue(bottom.getBlue() > 200 && bottom.getRed() < 60);
    assertFalse(
        new String(
                Files.readAllBytes(getStoredPath(urls.get(0))),
                StandardCharsets.ISO_8859_1)
            .contains(ExifJpeg.GPS_MARKER));

    var photo = findRow(urls.get(0));
    assertEquals("출사.jpg", photo.originalName);
    assertEquals(camera.length, photo.originalSize);
    assertEquals(Files.size(getStoredPath(urls.get(0))), photo.storedSize);
    assertEquals("A".repeat(100), photo.cameraModel);
    assertNotNull(photo.uploaderId);

    long id = createPost(admin, "BOARD", urls);
    mvc.perform(get("/api/posts/" + id).session(admin))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.photos.length()").value(2))
        .andExpect(jsonPath("$.photos[0].url").value(urls.get(0)))
        .andExpect(jsonPath("$.photos[0].width").value(20))
        .andExpect(jsonPath("$.photos[0].height").value(40))
        .andExpect(jsonPath("$.photos[0].exif.takenAt").value("2026-12-25T14:03:22"))
        .andExpect(jsonPath("$.photos[0].exif.cameraMake").value("Sony"))
        .andExpect(jsonPath("$.photos[0].exif.lensModel").value("FE 50mm F2.8"))
        .andExpect(jsonPath("$.photos[0].exif.focalLength").value(50.0))
        .andExpect(jsonPath("$.photos[0].exif.aperture").value(2.8))
        .andExpect(jsonPath("$.photos[0].exif.exposureTime").value("1/250"))
        .andExpect(jsonPath("$.photos[0].exif.iso").value(400))
        .andExpect(jsonPath("$.photos[0].exif.length()").value(8))
        .andExpect(jsonPath("$.photos[1].exif").isEmpty());
    mvc.perform(get("/api/posts?category=BOARD").session(admin))
        .andExpect(jsonPath("$[0].photos.length()").value(0));
  }

  @Test
  void damagedExifDoesNotRejectThePhoto() throws Exception {
    var admin = login("20260001");
    byte[] broken = Arrays.copyOf(ExifJpeg.createTiff(6, "A7"), 30);
    Arrays.fill(broken, 8, 30, (byte) 0xFF);
    var urls = batch(admin, "BOARD", createJpeg("broken.jpg", ExifJpeg.createWithExif(40, 20, broken)));
    assertEquals(40, findRow(urls.get(0)).width);
    assertNull(findRow(urls.get(0)).cameraModel);
  }

  @Test
  void failedBatchLeavesNoFilesOrRows() throws Exception {
    var admin = login("20260001");
    int rows = photoRows.findAll().size();
    long files;
    try (var list = Files.list(UPLOADS)) {
      files = list.count();
    }
    mvc.perform(
            multipart("/api/uploads/batch")
                .file(createJpeg("good.jpg", ExifJpeg.createPlain(10, 10)))
                .file(createJpeg("bad.jpg", "not-an-image".getBytes()))
                .param("category", "BOARD")
                .session(admin)
                .with(csrf()))
        .andExpect(status().isBadRequest());
    assertEquals(rows, photoRows.findAll().size());
    try (var list = Files.list(UPLOADS)) {
      assertEquals(files, list.count());
    }
  }

  @Test
  void visitorsSeeOnlyPhotosOfPublicPlaces() throws Exception {
    var admin = login("20260001");
    var user = create(admin, "USER");
    var session = login(user.get("studentNumber").asText());
    var urls =
        batch(
            session,
            "PHOTO",
            imageFile("photo-1.png", 100),
            imageFile("photo-2.png", 100),
            imageFile("board.png", 100),
            imageFile("critique.png", 100),
            imageFile("unused.png", 100),
            imageFile("avatar.png", 100));
    createPost(session, "PHOTO", urls.subList(0, 2));
    createPost(session, "BOARD", urls.subList(2, 3));
    createPost(session, "CRITIQUE", urls.subList(3, 4));
    mvc.perform(
            put("/api/me")
                .session(session)
                .with(csrf())
                .contentType("application/json")
                .content(json(Map.of("name", "프로필", "avatar", urls.get(5)))))
        .andExpect(status().isOk());
    for (int i : new int[] {0, 1, 5}) {
      var result =
          mvc.perform(get(urls.get(i)))
              .andExpect(status().isOk())
              .andExpect(content().contentType("image/jpeg"))
              .andReturn();
      String cache = result.getResponse().getHeader("Cache-Control");
      assertTrue(cache.contains("private") && !cache.contains("public"), cache);
      assertNull(result.getRequest().getSession(false), "viewing must not create a session");
    }
    for (int i : new int[] {2, 3, 4}) {
      mvc.perform(get(urls.get(i))).andExpect(status().isUnauthorized());
      mvc.perform(get(urls.get(i)).session(session)).andExpect(status().isOk());
    }
    long modified = Files.getLastModifiedTime(getStoredPath(urls.get(0))).toMillis();
    mvc.perform(get(urls.get(0)).header("If-Modified-Since", modified))
        .andExpect(status().isNotModified());
    Files.writeString(UPLOADS.resolve(getStoredPath(urls.get(0)).getFileName() + ".size"), "100");
    mvc.perform(get(urls.get(0) + ".size").session(admin)).andExpect(status().isNotFound());
    String missing = "/uploads/" + UUID.randomUUID() + ".jpg";
    mvc.perform(get(missing)).andExpect(status().isUnauthorized());
    mvc.perform(get(missing).session(admin)).andExpect(status().isNotFound());
  }

  @Test
  void photoAdministrationRequiresAdmin() throws Exception {
    var admin = login("20260001");
    var user = login(create(admin, "USER").get("studentNumber").asText());
    for (String path :
        List.of(
            "/api/admin/photos", "/api/admin/photos/summary", "/api/admin/photos/1/download")) {
      mvc.perform(get(path)).andExpect(status().isUnauthorized());
      mvc.perform(get(path).session(user)).andExpect(status().isForbidden());
    }
    mvc.perform(delete("/api/admin/photos/1").session(user).with(csrf()))
        .andExpect(status().isForbidden());
    mvc.perform(post("/api/admin/photos/cleanup").session(user).with(csrf()))
        .andExpect(status().isForbidden());
  }

  @Test
  void administratorsListSummarizeAndDownloadPhotos() throws Exception {
    var admin = login("20260001");
    var user = create(admin, "USER");
    long memberId = user.get("id").asLong();
    var session = login(user.get("studentNumber").asText());
    var urls =
        batch(
            session,
            "PHOTO",
            createJpeg("한강 야경.JPG", ExifJpeg.createPlain(400, 300)),
            createJpeg("small.jpg", ExifJpeg.createPlain(10, 10)),
            createJpeg("unused.jpg", ExifJpeg.createPlain(20, 20)));
    long postId = createPost(session, "PHOTO", urls.subList(0, 2));
    String mine = "/api/admin/photos?uploaderId=" + memberId;
    mvc.perform(get(mine).session(admin))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalItems").value(3))
        .andExpect(jsonPath("$.items[0].url").value(urls.get(2)))
        .andExpect(jsonPath("$.items[0].usages.length()").value(0))
        .andExpect(jsonPath("$.items[0].uploaderName").value("테스트 부원"));
    mvc.perform(get(mine + "&sort=LARGEST&size=1&page=0").session(admin))
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].url").value(urls.get(0)))
        .andExpect(jsonPath("$.items[0].usages.length()").value(1))
        .andExpect(jsonPath("$.items[0].usages[0].type").value("PHOTO"))
        .andExpect(jsonPath("$.items[0].usages[0].postId").value(postId))
        .andExpect(jsonPath("$.items[0].usages[0].title").value("사진 관리"))
        .andExpect(jsonPath("$.totalPages").value(3));
    mvc.perform(get(mine + "&page=9").session(admin))
        .andExpect(jsonPath("$.items.length()").value(0));
    mvc.perform(get(mine + "&usage=UNUSED").session(admin))
        .andExpect(jsonPath("$.totalItems").value(1));
    mvc.perform(get(mine + "&usage=BOARD").session(admin))
        .andExpect(jsonPath("$.totalItems").value(0));
    mvc.perform(get(mine).param("q", "야경").session(admin))
        .andExpect(jsonPath("$.totalItems").value(1));
    mvc.perform(get(mine).param("q", "테스트").session(admin))
        .andExpect(jsonPath("$.totalItems").value(3));
    for (String bad : List.of("&size=101", "&size=0", "&page=-1", "&usage=X", "&sort=X"))
      mvc.perform(get(mine + bad).session(admin)).andExpect(status().isBadRequest());

    long bytes = 0;
    for (String url : urls) bytes += Files.size(getStoredPath(url));
    mvc.perform(get("/api/admin/photos/summary").session(admin))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalCount").value(photoRows.findAll().size()))
        .andExpect(jsonPath("$.diskTotalBytes").isNumber())
        .andExpect(
            jsonPath("$.byUploader[?(@.memberId == " + memberId + ")].count")
                .value(Matchers.hasItem(3)))
        .andExpect(
            jsonPath("$.byUploader[?(@.memberId == " + memberId + ")].bytes")
                .value(Matchers.hasItem((int) bytes)));

    var response =
        mvc.perform(
                get("/api/admin/photos/" + findRow(urls.get(0)).id + "/download").session(admin))
            .andExpect(status().isOk())
            .andExpect(content().contentType("image/jpeg"))
            .andReturn()
            .getResponse();
    assertArrayEquals(Files.readAllBytes(getStoredPath(urls.get(0))), response.getContentAsByteArray());
    String date =
        LocalDate.ofInstant(
                findRow(urls.get(0)).createdAt, ZoneId.of("Asia/Seoul"))
            .toString();
    assertEquals(
        "테스트 부원_" + date + "_한강 야경.jpg",
        ContentDisposition.parse(
                response.getHeader("Content-Disposition"))
            .getFilename());
  }

  @Test
  void onlyUnusedPhotosCanBeDeletedAndCleanupKeepsDrafts() throws Exception {
    var admin = login("20260001");
    var urls =
        batch(
            admin,
            "BOARD",
            imageFile("used.png", 100),
            imageFile("draft.png", 100),
            imageFile("old.png", 100),
            imageFile("old-used.png", 100));
    long postId = createPost(admin, "BOARD", List.of(urls.get(0), urls.get(3)));
    String used = "/api/admin/photos/" + findRow(urls.get(0)).id;
    mvc.perform(delete(used).session(admin).with(csrf()))
        .andExpect(status().isConflict());
    assertTrue(Files.exists(getStoredPath(urls.get(0))));

    // created_at is not updatable, so re-register the two files with an old date.
    for (int i : new int[] {2, 3}) {
      photoRows.delete(findRow(urls.get(i)).id);
      Files.setLastModifiedTime(
          getStoredPath(urls.get(i)),
          FileTime.from(
              Instant.now().minus(Duration.ofHours(25))));
    }
    backfill.run();
    var result =
        mvc.perform(post("/api/admin/photos/cleanup").session(admin).with(csrf()))
            .andExpect(status().isOk())
            .andReturn();
    var cleanup = mapper.readTree(result.getResponse().getContentAsString());
    assertTrue(cleanup.get("deletedCount").asLong() >= 1);
    assertTrue(cleanup.get("freedBytes").asLong() > 0);
    assertFalse(Files.exists(getStoredPath(urls.get(2))));
    assertNull(findRow(urls.get(2)));
    for (int i : new int[] {0, 1, 3}) {
      assertTrue(Files.exists(getStoredPath(urls.get(i))));
      assertNotNull(findRow(urls.get(i)));
    }

    mvc.perform(delete("/api/posts/" + postId).session(admin).with(csrf()))
        .andExpect(status().isNoContent());
    assertTrue(Files.exists(getStoredPath(urls.get(0))), "deleting a post keeps its photos");
    mvc.perform(delete(used).session(admin).with(csrf())).andExpect(status().isNoContent());
    assertFalse(Files.exists(getStoredPath(urls.get(0))));
    mvc.perform(delete(used).session(admin).with(csrf())).andExpect(status().isNotFound());
  }

  @Test
  void backfillRegistersOldFilesAndSurvivesDamage() throws Exception {
    String old = "/uploads/" + UUID.randomUUID() + ".jpg";
    String damaged = "/uploads/" + UUID.randomUUID() + ".jpg";
    String missing = "/uploads/" + UUID.randomUUID() + ".jpg";
    Files.write(getStoredPath(old), ExifJpeg.createPlain(40, 20));
    Files.writeString(getStoredPath(old + ".size"), "12345");
    var modified = Instant.parse("2025-03-01T00:00:00Z");
    Files.setLastModifiedTime(getStoredPath(old), FileTime.from(modified));
    Files.writeString(getStoredPath(damaged), "damaged");
    var gone = new Photo();
    gone.url = missing;
    photoRows.save(gone);
    backfill.run();
    backfill.run(); // Repeating it changes nothing.
    var photo = findRow(old);
    assertEquals(modified, photo.createdAt);
    assertNull(photo.uploaderId);
    assertEquals(12345, photo.originalSize);
    assertEquals(Files.size(getStoredPath(old)), photo.storedSize);
    assertEquals(40, photo.width);
    assertEquals(20, photo.height);
    assertEquals(7, findRow(damaged).storedSize);
    assertNull(findRow(damaged).width);
    assertNull(findRow(missing).storedSize);
  }

  private Map<String, Object> createActivityInput(String date, String place) {
    return new HashMap<>(
        Map.of(
            "generation", 12, "date", date, "place", place, "latitude", 37.5, "longitude", 127.1));
  }

  private long createActivity(MockHttpSession admin, String date, String place) throws Exception {
    var result =
        mvc.perform(
                post("/api/admin/activities")
                    .session(admin)
                    .with(csrf())
                    .contentType("application/json")
                    .content(json(createActivityInput(date, place))))
            .andExpect(status().isCreated())
            .andReturn();
    return mapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
  }

  private List<Long> findActivityIds() throws Exception {
    var result = mvc.perform(get("/api/activities")).andExpect(status().isOk()).andReturn();
    List<Long> ids = new ArrayList<>();
    for (var activity : mapper.readTree(result.getResponse().getContentAsString()))
      ids.add(activity.get("id").asLong());
    return ids;
  }

  @Test
  void activitiesArePublicSortedAndEditableByAdministrators() throws Exception {
    var admin = login("20260001");
    long older = createActivity(admin, "2026-03-01", "서울숲");
    long first = createActivity(admin, "2026-05-10", "한강공원");
    long second = createActivity(admin, "2026-05-10", " 북촌 ");
    List<Long> ids = findActivityIds();
    ids.retainAll(List.of(older, first, second));
    assertEquals(List.of(second, first, older), ids);
    mvc.perform(get("/api/activities"))
        .andExpect(jsonPath("$[0].length()").value(6))
        .andExpect(
            jsonPath("$[?(@.id == " + second + ")].place").value(Matchers.hasItem("북촌")))
        .andExpect(
            jsonPath("$[?(@.id == " + second + ")].date").value(Matchers.hasItem("2026-05-10")));

    var changes = createActivityInput("2026-06-01", "제주");
    changes.put("generation", 999);
    changes.put("latitude", -90);
    changes.put("longitude", 180);
    mvc.perform(
            put("/api/admin/activities/" + older)
                .session(admin)
                .with(csrf())
                .contentType("application/json")
                .content(json(changes)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(older))
        .andExpect(jsonPath("$.generation").value(999))
        .andExpect(jsonPath("$.date").value("2026-06-01"))
        .andExpect(jsonPath("$.place").value("제주"))
        .andExpect(jsonPath("$.latitude").value(-90.0))
        .andExpect(jsonPath("$.longitude").value(180.0));
    ids = findActivityIds();
    ids.retainAll(List.of(older, first, second));
    assertEquals(List.of(older, second, first), ids);

    mvc.perform(delete("/api/admin/activities/" + older).session(admin).with(csrf()))
        .andExpect(status().isNoContent());
    assertFalse(findActivityIds().contains(older));
    mvc.perform(delete("/api/admin/activities/" + older).session(admin).with(csrf()))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("HTTP_404"));
    mvc.perform(
            put("/api/admin/activities/" + older)
                .session(admin)
                .with(csrf())
                .contentType("application/json")
                .content(json(changes)))
        .andExpect(status().isNotFound());
  }

  @Test
  void activityInputIsValidated() throws Exception {
    var admin = login("20260001");
    int count = findActivityIds().size();
    Map<String, List<Object>> invalid =
        Map.of(
            "generation", List.of(0, 1000, "열둘"),
            "date", List.of("2026-02-30", "2026/05/10", "", 20260510),
            "place", List.of(" ", "가".repeat(101)),
            "latitude", List.of(-90.1, 90.1),
            "longitude", List.of(-180.1, 180.1));
    for (var field : invalid.entrySet()) {
      List<Object> values = new ArrayList<>(field.getValue());
      values.add(null); // Every field is required.
      for (Object value : values) {
        var input = createActivityInput("2026-05-10", "한강공원");
        input.put(field.getKey(), value);
        mvc.perform(
                post("/api/admin/activities")
                    .session(admin)
                    .with(csrf())
                    .contentType("application/json")
                    .content(json(input)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
      }
    }
    assertEquals(count, findActivityIds().size());
  }

  @Test
  void onlyAdministratorsChangeActivities() throws Exception {
    var admin = login("20260001");
    long id = createActivity(admin, "2026-04-01", "인사동");
    var user = login(create(admin, "USER").get("studentNumber").asText());
    String body = json(createActivityInput("2026-04-02", "변경 시도"));
    mvc.perform(
            post("/api/admin/activities")
                .with(csrf())
                .contentType("application/json")
                .content(body))
        .andExpect(status().isUnauthorized());
    mvc.perform(
            post("/api/admin/activities")
                .session(admin)
                .contentType("application/json")
                .content(body))
        .andExpect(status().isForbidden()); // No CSRF token.
    mvc.perform(
            post("/api/admin/activities")
                .session(user)
                .with(csrf())
                .contentType("application/json")
                .content(body))
        .andExpect(status().isForbidden());
    mvc.perform(
            put("/api/admin/activities/" + id)
                .session(user)
                .with(csrf())
                .contentType("application/json")
                .content(body))
        .andExpect(status().isForbidden());
    mvc.perform(delete("/api/admin/activities/" + id).session(user).with(csrf()))
        .andExpect(status().isForbidden());
    assertTrue(findActivityIds().contains(id));
  }
}
