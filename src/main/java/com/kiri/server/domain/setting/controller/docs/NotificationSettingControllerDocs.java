package com.kiri.server.domain.setting.controller.docs;

import com.kiri.server.domain.setting.dto.SettingReqDTO;
import com.kiri.server.domain.setting.dto.SettingResDTO;
import com.kiri.server.global.apiPayload.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.RequestBody;

@Tag(name = "알림 설정 API")
public interface NotificationSettingControllerDocs {

    String UNAUTHORIZED = """
            {
                "isSuccess": false,
                "code": "COMMON401_1",
                "message": "인증이 필요합니다.",
                "result": null
            }
            """;
    String MEMBER_NOT_FOUND = """
            {
                "isSuccess": false,
                "code": "MEMBER404_1",
                "message": "존재하지 않는 회원입니다.",
                "result": null
            }
            """;
    String SERVER_ERROR = """
            {
                "isSuccess": false,
                "code": "COMMON500_1",
                "message": "서버 내부 오류가 발생했습니다.",
                "result": null
            }
            """;

    @Operation(
            summary = "알림 설정 조회 API",
            description = """
                    # 알림 설정 조회
                    로그인한 회원의 알림 설정을 조회합니다.

                    ## 요청 형식
                    - **Header**
                        - Authorization: Bearer {Access Token}

                    ## 응답
                    - allNotificationEnabled : 전체 푸시 알림 수신 여부
                    - questionReminderTime : 오늘의 질문 미응답 알림 시간 (HH:mm)

                    ## 동작 방식
                    - 설정이 없는 회원(이전에 가입한 회원 등)은 기본값(켜짐, 20:00)으로 만들어 돌려줍니다.
                    """
    )
    @ApiResponses(value = {
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "성공",
                    content = @Content(mediaType = "application/json", examples = @ExampleObject(value = """
                            {
                                "isSuccess": true,
                                "code": "SETTING200_1",
                                "message": "알림 설정 조회에 성공했습니다.",
                                "result": {
                                    "allNotificationEnabled": true,
                                    "questionReminderTime": "20:00"
                                }
                            }
                            """))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "인증 실패",
                    content = @Content(mediaType = "application/json", examples = @ExampleObject(value = UNAUTHORIZED))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "회원 없음 또는 탈퇴",
                    content = @Content(mediaType = "application/json", examples = @ExampleObject(value = MEMBER_NOT_FOUND))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "500", description = "서버 오류",
                    content = @Content(mediaType = "application/json", examples = @ExampleObject(value = SERVER_ERROR)))
    })
    ApiResponse<SettingResDTO.NotificationSetting> getNotificationSetting(@Parameter(hidden = true) @AuthenticationPrincipal Long memberId);

    @Operation(
            summary = "알림 설정 수정 API",
            description = """
                    # 알림 설정 수정
                    보낸 항목만 바꾸고, 바뀐 뒤의 전체 설정을 돌려줍니다. 생략한 항목은 그대로 둡니다.

                    ## 요청 형식
                    - **Header**
                        - Content-Type: application/json
                        - Authorization: Bearer {Access Token}
                    - **Body** (모두 선택)
                        - allNotificationEnabled : 전체 푸시 알림 수신 여부
                        - questionReminderTime : 오늘의 질문 미응답 알림 시간. `HH:mm` 형식, 09:00~21:59

                    ## 동작 방식
                    - 전체 알림을 끄면 푸시만 보내지 않고, 알림함(인앱) 알림은 계속 쌓입니다. 이미 발송 대기 중인 알림도 푸시를 보내지 않습니다.
                    - 질문 알림 시간은 오늘의 질문에 아직 답하지 않았을 때 그 시각에 한 번 알림을 보냅니다.
                        - 오늘 이미 지난 시각으로 바꾸면 오늘은 보내지 않고 내일부터 적용됩니다.
                        - 오늘 이미 받은 회원은 같은 날 다시 받지 않습니다.
                    """
    )
    @ApiResponses(value = {
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "성공",
                    content = @Content(mediaType = "application/json", examples = @ExampleObject(value = """
                            {
                                "isSuccess": true,
                                "code": "SETTING200_2",
                                "message": "알림 설정이 변경되었습니다.",
                                "result": {
                                    "allNotificationEnabled": false,
                                    "questionReminderTime": "21:30"
                                }
                            }
                            """))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "잘못된 요청",
                    content = @Content(mediaType = "application/json", examples = {
                            @ExampleObject(name = "허용 범위 밖의 시간 (예: 08:30, 22:00)", value = """
                                    {
                                        "isSuccess": false,
                                        "code": "SETTING400_1",
                                        "message": "질문 알림 시간은 09:00부터 21:59 사이로 설정해 주세요.",
                                        "result": null
                                    }
                                    """),
                            @ExampleObject(name = "시간 형식 오류 (예: 20:00:30, 8시)", value = """
                                    {
                                        "isSuccess": false,
                                        "code": "COMMON400_1",
                                        "message": "잘못된 요청입니다.",
                                        "result": {
                                            "global": "요청 Body 형식이 잘못되었습니다."
                                        }
                                    }
                                    """)
                    })),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "인증 실패",
                    content = @Content(mediaType = "application/json", examples = @ExampleObject(value = UNAUTHORIZED))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "회원 없음 또는 탈퇴",
                    content = @Content(mediaType = "application/json", examples = @ExampleObject(value = MEMBER_NOT_FOUND))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "500", description = "서버 오류",
                    content = @Content(mediaType = "application/json", examples = @ExampleObject(value = SERVER_ERROR)))
    })
    ApiResponse<SettingResDTO.NotificationSetting> updateNotificationSetting(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @RequestBody SettingReqDTO.UpdateNotification request);
}
