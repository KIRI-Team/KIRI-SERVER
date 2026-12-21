package com.kiri.server.domain.mission.controller.docs;

import com.kiri.server.domain.mission.dto.MissionReqDTO;
import com.kiri.server.domain.mission.dto.MissionResDTO;
import com.kiri.server.global.apiPayload.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.security.core.annotation.AuthenticationPrincipal;

import java.util.List;

@Tag(name = "미션 API")
public interface MissionControllerDocs {

    @Operation(
            summary = "미션 피드 조회 API",
            description = """
                    # 미션 피드 조회

                    ## 요청 형식
                    - 헤더: Authorization: Bearer {JWT 토큰}
                    - Query: 모든 필터는 선택이며 함께 사용할 수 있습니다.

                    미션 탭 피드를 신규순으로 조회합니다. 공개 중(ACTIVE)이고 기간이 끝나지 않은 미션만 반환합니다.

                    ## 필터
                    - category: 6개 카테고리 중 하나
                    - regionCode: 2자리면 시·도, 5자리면 시·군·구 기준
                    - distance: 기준 위치로부터 km 이내
                    - 기준 위치: latitude·longitude가 있으면 그 좌표, 없으면 가족공간의 우리 집 위치입니다.
                      둘 다 없으면(가족이 없거나 우리 집 위치 미등록) 거리 필터와 distance 값 없이 조회합니다.
                    - date: 기간형은 기간 안일 때만, 상시 장소형은 항상 포함
                    - time: 그 시각에 운영 중인 미션. 미션 운영시간이 없으면 장소 운영시간 기준
                    - isFree / maxPrice: 무료만 또는 최대 가격 이하. isFree가 true면 maxPrice는 무시합니다.
                    - 가격·운영시간 정보가 없는 미션은 필터에서 제외하지 않습니다.

                    ## 끼리 픽
                    - 운영자가 노출 중인 끼리 픽 미션은 첫 페이지(cursor 없음) 맨 앞에 운영자 순서대로 나오고, 이후 페이지 목록에서는 중복되지 않습니다. 필터에 맞지 않는 픽 미션은 나오지 않습니다.
                    - 끼리 픽으로 노출된 카드는 kiriPick(kiriPickId·headline·description·imageUrl)이 채워지고, 일반 카드는 null입니다.
                    - 끼리 픽 카드를 버킷에 저장할 때는 kiriPickId를 함께 보내 주세요.

                    ## 페이지
                    첫 조회는 cursor 없이 요청하고, 다음 조회부터 응답의 nextCursor를 넣습니다. hasNext가 false면 마지막입니다.
                    """
    )
    @ApiResponses(value = {
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "조회 성공",
                    content = @Content(
                            mediaType = "application/json",
                            examples = @ExampleObject(value = """
                                    {
                                      "isSuccess": true,
                                      "code": "MISSION200_1",
                                      "message": "미션 피드 조회 성공",
                                      "result": {
                                        "missions": [
                                          {
                                            "missionId": 130,
                                            "title": "국립현대미술관 서울 관람하기",
                                            "imageUrl": "https://tong.visitkorea.or.kr/cms/resource/00/0000000_image2_1.jpg",
                                            "imageSource": "한국관광공사 (공공누리 제1유형)",
                                            "category": "EXHIBITION",
                                            "missionType": "PERMANENT",
                                            "placeName": "국립현대미술관 서울",
                                            "startDate": null,
                                            "endDate": null,
                                            "price": 0,
                                            "distance": 2.4,
                                            "kiriPick": null
                                          }
                                        ],
                                        "nextCursor": 130,
                                        "hasNext": true
                                      }
                                    }
                                    """)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "400",
                    description = "파라미터 형식 오류(COMMON400_1) / 거리 값 오류(MISSION400_1) / 위도·경도 중 하나만 입력(MISSION400_2) / 지역 코드 형식 오류(MISSION400_3)",
                    content = @Content(
                            mediaType = "application/json",
                            examples = {
                                    @ExampleObject(
                                            name = "파라미터 형식 오류",
                                            value = """
                                                    {
                                                      "isSuccess": false,
                                                      "code": "COMMON400_1",
                                                      "message": "잘못된 요청입니다.",
                                                      "result": {
                                                        "size": "size는 1 이상 50 이하여야 합니다."
                                                      }
                                                    }
                                                    """
                                    ),
                                    @ExampleObject(
                                            name = "거리 값 오류",
                                            value = """
                                                    {
                                                      "isSuccess": false,
                                                      "code": "MISSION400_1",
                                                      "message": "거리는 1, 3, 5, 10km 중 하나여야 합니다.",
                                                      "result": null
                                                    }
                                                    """
                                    ),
                                    @ExampleObject(
                                            name = "위도·경도 중 하나만 입력",
                                            value = """
                                                    {
                                                      "isSuccess": false,
                                                      "code": "MISSION400_2",
                                                      "message": "위도와 경도는 함께 입력해야 합니다.",
                                                      "result": null
                                                    }
                                                    """
                                    ),
                                    @ExampleObject(
                                            name = "지역 코드 형식 오류",
                                            value = """
                                                    {
                                                      "isSuccess": false,
                                                      "code": "MISSION400_3",
                                                      "message": "지역 코드는 2자리 또는 5자리여야 합니다.",
                                                      "result": null
                                                    }
                                                    """
                                    )
                            }
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "401",
                    description = "인증 실패 - 토큰 미삽입(COMMON401_1) / 유효하지 않은 토큰(AUTH401_1) / 토큰 만료(AUTH401_2)",
                    content = @Content(
                            mediaType = "application/json",
                            examples = {
                                    @ExampleObject(
                                            name = "토큰 미삽입",
                                            value = """
                                                    {
                                                      "isSuccess": false,
                                                      "code": "COMMON401_1",
                                                      "message": "인증이 필요합니다.",
                                                      "result": null
                                                    }
                                                    """
                                    ),
                                    @ExampleObject(
                                            name = "유효하지 않은 토큰",
                                            value = """
                                                    {
                                                      "isSuccess": false,
                                                      "code": "AUTH401_1",
                                                      "message": "유효하지 않은 토큰입니다.",
                                                      "result": null
                                                    }
                                                    """
                                    ),
                                    @ExampleObject(
                                            name = "토큰 만료",
                                            value = """
                                                    {
                                                      "isSuccess": false,
                                                      "code": "AUTH401_2",
                                                      "message": "토큰이 만료되었습니다.",
                                                      "result": null
                                                    }
                                                    """
                                    )
                            }
                    )
            )
    })
    ApiResponse<MissionResDTO.Feed> getFeed(
            @Parameter(hidden = true) Long memberId,
            @Valid @ParameterObject MissionReqDTO.FeedCondition condition
    );

    @Operation(
            summary = "미션 상세 조회 API",
            description = """
                    # 미션 상세 조회

                    ## 요청 형식
                    - 헤더: Authorization: Bearer {JWT 토큰}
                    - Path: missionId

                    미션과 장소, 추천 활동(steps), 공식 출처를 조회합니다.
                    공개 중(ACTIVE)이거나 기간이 끝난(ENDED) 미션만 조회할 수 있고, 나머지 상태는 404를 반환합니다.

                    ## 값 규칙
                    - description은 화면 3줄 기준으로 최대 90자까지 줄여서 내려줍니다. 앞에서부터 문장 단위로 자르고, 문장 중간에서 끊기는 설명은 미리 만들어 둔 AI 요약을 내려줍니다. 요약이 아직 없으면 어절 단위로 자른 뒤 '…'를 붙입니다.
                    - imageUrl이 null이면 기본 이미지를 사용합니다. imageSource는 이미지가 있을 때만 내려갑니다.
                    - price는 0이면 무료, null이면 정보 없음입니다.
                    - openingTime·closingTime은 미션 값이 없으면 장소 운영시간을 사용하고, 둘 다 없으면 null입니다.
                    - durationMinMinutes·durationMaxMinutes는 예상 활동시간을 분 단위 범위로 내려줍니다.
                    - walkingLevel은 예상 걷기량으로 LOW(적음)·MEDIUM(보통)·HIGH(많음)이며, 판단할 정보가 없으면 null입니다.
                    - bucketState는 로그인한 회원 본인의 버킷 저장 상태입니다. NONE(저장 이력 없음, "버킷에 저장"), SAVED(SAVED·SCHEDULED 버킷 있음, "저장됨"), COMPLETED_ONLY(완료된 버킷만 있음, "다시 버킷에 저장")입니다.
                    - bucketSaved는 bucketState가 SAVED일 때만 true입니다. 가족이 없는 회원은 항상 NONE·false입니다.
                    - averageRating은 이 활동에 별점을 남긴 전체 사용자의 평균(소수 첫째 자리)이고, reviewCount는 그 별점 수입니다. 별점이 없으면 averageRating은 null, reviewCount는 0입니다.
                    - weeklyMission은 이 미션이 내 가족의 이번 주 미션일 때 true입니다. 가족이 없는 회원은 항상 false입니다.
                    - recommendationReason은 이번 주 미션을 추천한 근거가 된 가족 답변입니다. weeklyMission이 false이거나 근거 답변이 없으면 null이고, 이때 사유 박스 표시 여부는 화면에서 정합니다.
                        - headline: 접힌 박스에 보여줄 대표 답변입니다. ("마마가 '…'라고 답해서 추천했어요") answer는 원문 그대로 내려가므로 길면 화면에서 줄여 주세요.
                        - question·questionDate: 근거가 된 질문과 그 질문 날짜입니다. "3주 전 답변"처럼 날짜 문구는 questionDate로 만들어 주세요.
                        - answers: 펼친 목록입니다. 탈퇴하지 않은 현재 가족 구성원 전원이며, 대표 답변자 → 답한 구성원 → 답하지 않은 구성원 순입니다. 질문 날짜 이후 가족에 들어온 구성원도 isAnswered false로 포함됩니다.
                        - 대표 답변자가 탈퇴했으면 recommendationReason은 null입니다.
                    - place.mapUrl은 장소 위치를 여는 네이버 지도 링크입니다. 장소명이 이미 인코딩되어 있으니 그대로 외부 브라우저로 엽니다.
                    - place.nearestSubway는 장소에서 가장 가까운 지하철 출구입니다. 1km 안에 출구가 없거나 조회에 실패하면 null이고, 이때는 지하철 줄을 숨깁니다.
                      - stationName은 "광화문역"처럼 "역"까지 포함합니다. lines는 그 출구를 쓰는 호선이고, 알 수 없으면 빈 배열입니다.
                      - exitNo는 "2", "1-1"처럼 숫자만 내려줍니다. distanceMeters는 장소에서 출구까지 직선거리(m)라 실제 도보 거리보다 짧습니다.
                    """
    )
    @ApiResponses(value = {
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "조회 성공",
                    content = @Content(
                            mediaType = "application/json",
                            examples = @ExampleObject(value = """
                                    {
                                      "isSuccess": true,
                                      "code": "MISSION200_2",
                                      "message": "미션 상세 조회 성공",
                                      "result": {
                                        "missionId": 130,
                                        "title": "국립현대미술관 서울 관람하기",
                                        "description": "한국 근현대 미술 작품을 상설·기획 전시로 만날 수 있는 미술관입니다.",
                                        "category": "EXHIBITION",
                                        "missionType": "PERMANENT",
                                        "status": "ACTIVE",
                                        "indoorOutdoor": "INDOOR",
                                        "imageUrl": "https://tong.visitkorea.or.kr/cms/resource/00/0000000_image2_1.jpg",
                                        "imageSource": "한국관광공사 (공공누리 제1유형)",
                                        "startDate": null,
                                        "endDate": null,
                                        "openingTime": "10:00",
                                        "closingTime": "18:00",
                                        "price": 0,
                                        "durationMinMinutes": 60,
                                        "durationMaxMinutes": 120,
                                        "walkingLevel": "MEDIUM",
                                        "sourceUrl": "https://korean.visitkorea.or.kr/detail/ms_detail.do?cotid=...",
                                        "place": {
                                          "placeId": 52,
                                          "name": "국립현대미술관 서울",
                                          "address": "서울특별시 종로구 삼청로 30",
                                          "latitude": 37.5786,
                                          "longitude": 126.98,
                                          "mapUrl": "https://map.naver.com/p?lng=126.98&lat=37.5786&title=%EA%B5%AD%EB%A6%BD%ED%98%84%EB%8C%80%EB%AF%B8%EC%88%A0%EA%B4%80%20%EC%84%9C%EC%9A%B8",
                                          "nearestSubway": {
                                            "stationName": "안국역",
                                            "lines": ["3호선"],
                                            "exitNo": "1",
                                            "distanceMeters": 812
                                          }
                                        },
                                        "steps": [
                                          { "title": "상설 전시 관람하기", "description": "마음에 드는 작품 고르기" }
                                        ],
                                        "bucketSaved": false,
                                        "bucketState": "NONE",
                                        "averageRating": 4.5,
                                        "reviewCount": 12,
                                        "weeklyMission": true,
                                        "recommendationReason": {
                                          "headline": {
                                            "memberId": 3,
                                            "nickname": "마마",
                                            "familyRole": "MOTHER",
                                            "characterImageUrl": "https://cdn.kiri.app/characters/mother.png",
                                            "isMe": false,
                                            "isAnswered": true,
                                            "answer": "미술관에서 그림 구경하기"
                                          },
                                          "question": "이번 주 가족과 함께 한 시간의 여유가 생기면 무엇을 하고 싶나요?",
                                          "questionDate": "2026-12-17",
                                          "answers": [
                                            {
                                              "memberId": 3,
                                              "nickname": "마마",
                                              "familyRole": "MOTHER",
                                              "characterImageUrl": "https://cdn.kiri.app/characters/mother.png",
                                              "isMe": false,
                                              "isAnswered": true,
                                              "answer": "미술관에서 그림 구경하기"
                                            },
                                            {
                                              "memberId": 5,
                                              "nickname": "딸",
                                              "familyRole": "DAUGHTER",
                                              "characterImageUrl": "https://cdn.kiri.app/characters/daughter.png",
                                              "isMe": true,
                                              "isAnswered": true,
                                              "answer": "전시 보고 카페 가기"
                                            },
                                            {
                                              "memberId": 4,
                                              "nickname": "빠빠",
                                              "familyRole": "FATHER",
                                              "characterImageUrl": "https://cdn.kiri.app/characters/father.png",
                                              "isMe": false,
                                              "isAnswered": false,
                                              "answer": null
                                            }
                                          ]
                                        }
                                      }
                                    }
                                    """)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "400",
                    description = "missionId 형식 오류(COMMON400_1)",
                    content = @Content(
                            mediaType = "application/json",
                            examples = @ExampleObject(value = """
                                    {
                                      "isSuccess": false,
                                      "code": "COMMON400_1",
                                      "message": "잘못된 요청입니다.",
                                      "result": null
                                    }
                                    """)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "401",
                    description = "인증 실패 - 토큰 미삽입(COMMON401_1) / 유효하지 않은 토큰(AUTH401_1) / 토큰 만료(AUTH401_2)",
                    content = @Content(
                            mediaType = "application/json",
                            examples = {
                                    @ExampleObject(
                                            name = "토큰 미삽입",
                                            value = """
                                                    {
                                                      "isSuccess": false,
                                                      "code": "COMMON401_1",
                                                      "message": "인증이 필요합니다.",
                                                      "result": null
                                                    }
                                                    """
                                    ),
                                    @ExampleObject(
                                            name = "유효하지 않은 토큰",
                                            value = """
                                                    {
                                                      "isSuccess": false,
                                                      "code": "AUTH401_1",
                                                      "message": "유효하지 않은 토큰입니다.",
                                                      "result": null
                                                    }
                                                    """
                                    ),
                                    @ExampleObject(
                                            name = "토큰 만료",
                                            value = """
                                                    {
                                                      "isSuccess": false,
                                                      "code": "AUTH401_2",
                                                      "message": "토큰이 만료되었습니다.",
                                                      "result": null
                                                    }
                                                    """
                                    )
                            }
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "404",
                    description = "없는 미션이거나 노출할 수 없는 상태(MISSION404_1)",
                    content = @Content(
                            mediaType = "application/json",
                            examples = @ExampleObject(value = """
                                    {
                                      "isSuccess": false,
                                      "code": "MISSION404_1",
                                      "message": "존재하지 않는 미션입니다.",
                                      "result": null
                                    }
                                    """)
                    )
            )
    })
    ApiResponse<MissionResDTO.Detail> getDetail(
            @Parameter(hidden = true) Long memberId,
            @Parameter(description = "미션 ID", example = "130") Long missionId
    );

    @Operation(
            summary = "미션 상세 근처 놀거리 조회 API",
            description = """
                    # 미션 상세 근처 놀거리 조회

                    ## 요청 형식
                    - 헤더: Authorization: Bearer {JWT 토큰}
                    - Path: missionId

                    일정을 잡기 전에 미션 상세에서 보는 근처 놀거리입니다. 약속 당일 근처 놀거리는 일정 근처 놀거리 API를 사용합니다.
                    미션 상세와 같이 공개 중(ACTIVE)이거나 기간이 끝난(ENDED) 미션만 조회할 수 있고, 나머지 상태는 404를 반환합니다.

                    ## 추천 기준
                    - 미션 장소 좌표 기준 반경 5km 안에서 오늘 운영 중인 공개 미션을 후보로 합니다.
                    - 미션 장소와 같은 장소의 미션은 제외합니다.
                    - 취향·컨디션 없이 가까운 순으로 정렬합니다.
                    - 같은 장소에 미션이 여러 개면 장소 하나로 묶고, 상위 5개만 반환합니다.

                    ## 값 규칙
                    - 응답 형식은 일정 근처 놀거리 API와 같습니다.
                    - missionId: 카드를 누르면 이 ID로 미션 상세 화면으로 이동합니다.
                    - region: 주소의 시·도와 시·군·구까지만 축약해 반환합니다. (예: 서울특별시 서초구 → 서울시 서초구)
                    - description: 미션 장소에서 1km 이내면 "미션 장소에서 가까운 곳이에요", 아니면 미션 소개 문구입니다.
                    - imageUrl: 장소 이미지가 없으면 미션 이미지, 둘 다 없으면 null입니다.
                    - price: 1인 기준 요금(원). 무료면 0, 정보가 없으면 null입니다.
                    - distance: 미션 장소로부터의 거리(km, 소수 첫째 자리)
                    - 추천할 장소가 없으면 빈 배열입니다.
                    """
    )
    @ApiResponses(value = {
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "조회 성공",
                    content = @Content(
                            mediaType = "application/json",
                            examples = {
                                    @ExampleObject(
                                            name = "추천 장소 있음",
                                            value = """
                                                    {
                                                      "isSuccess": true,
                                                      "code": "MISSION200_4",
                                                      "message": "근처 놀거리 조회 성공",
                                                      "result": [
                                                        {
                                                          "missionId": 241,
                                                          "placeName": "세빛섬",
                                                          "region": "서울시 서초구",
                                                          "description": "미션 장소에서 가까운 곳이에요",
                                                          "imageUrl": "https://tong.visitkorea.or.kr/cms/resource/00/1234500_image2_1.jpg",
                                                          "price": 0,
                                                          "distance": 0.8
                                                        }
                                                      ]
                                                    }
                                                    """
                                    ),
                                    @ExampleObject(
                                            name = "추천 장소 없음",
                                            value = """
                                                    {
                                                      "isSuccess": true,
                                                      "code": "MISSION200_4",
                                                      "message": "근처 놀거리 조회 성공",
                                                      "result": []
                                                    }
                                                    """
                                    )
                            }
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "400",
                    description = "missionId 형식 오류(COMMON400_1)",
                    content = @Content(
                            mediaType = "application/json",
                            examples = @ExampleObject(value = """
                                    {
                                      "isSuccess": false,
                                      "code": "COMMON400_1",
                                      "message": "잘못된 요청입니다.",
                                      "result": null
                                    }
                                    """)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "401",
                    description = "인증 실패 - 토큰 미삽입(COMMON401_1) / 유효하지 않은 토큰(AUTH401_1) / 토큰 만료(AUTH401_2)",
                    content = @Content(
                            mediaType = "application/json",
                            examples = {
                                    @ExampleObject(
                                            name = "토큰 미삽입",
                                            value = """
                                                    {
                                                      "isSuccess": false,
                                                      "code": "COMMON401_1",
                                                      "message": "인증이 필요합니다.",
                                                      "result": null
                                                    }
                                                    """
                                    ),
                                    @ExampleObject(
                                            name = "유효하지 않은 토큰",
                                            value = """
                                                    {
                                                      "isSuccess": false,
                                                      "code": "AUTH401_1",
                                                      "message": "유효하지 않은 토큰입니다.",
                                                      "result": null
                                                    }
                                                    """
                                    ),
                                    @ExampleObject(
                                            name = "토큰 만료",
                                            value = """
                                                    {
                                                      "isSuccess": false,
                                                      "code": "AUTH401_2",
                                                      "message": "토큰이 만료되었습니다.",
                                                      "result": null
                                                    }
                                                    """
                                    )
                            }
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "404",
                    description = "없는 미션이거나 노출할 수 없는 상태(MISSION404_1)",
                    content = @Content(
                            mediaType = "application/json",
                            examples = @ExampleObject(value = """
                                    {
                                      "isSuccess": false,
                                      "code": "MISSION404_1",
                                      "message": "존재하지 않는 미션입니다.",
                                      "result": null
                                    }
                                    """)
                    )
            )
    })
    ApiResponse<List<MissionResDTO.NearbyItem>> getNearby(
            @Parameter(description = "미션 ID", example = "130") Long missionId
    );

    @Operation(
            summary = "미션 상세 맞춤템 조회 API",
            description = """
                    # 미션 상세 맞춤템 조회

                    ## 요청 형식
                    - 헤더: Authorization: Bearer {JWT 토큰}
                    - Path: missionId

                    일정을 잡기 전에 미션 상세에서 보는 맞춤템입니다. 날씨를 반영한 맞춤템은 일정 맞춤템 API를 사용합니다.
                    미션 상세와 같이 공개 중(ACTIVE)이거나 기간이 끝난(ENDED) 미션만 조회할 수 있고, 나머지 상태는 404를 반환합니다.

                    ## 추천 기준
                    - 날씨 없이 미션 자체 근거로 만든 항목만 반환합니다.
                    - 공식 준비물 > 여벌옷·수건(물놀이) > 편한 신발(오래 걷는 활동) > 물(야외+원본 소요시간 3시간 이상) > 돗자리(잔디밭·피크닉) > 혜택 물품(지참 시 할인 등) 순이며, 최대 4개입니다.
                    - 근거가 없는 항목은 만들지 않으므로 4개보다 적을 수 있습니다.

                    ## 값 규칙
                    - 응답 형식은 일정 맞춤템 API와 같습니다.
                    - title: 준비물 이름
                    - description: 추천 이유 (예: "많이 걷는 일정이에요.")
                    - 맞춤템이 없으면 빈 배열입니다.
                    """
    )
    @ApiResponses(value = {
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "조회 성공",
                    content = @Content(
                            mediaType = "application/json",
                            examples = {
                                    @ExampleObject(
                                            name = "맞춤템 있음",
                                            value = """
                                                    {
                                                      "isSuccess": true,
                                                      "code": "MISSION200_5",
                                                      "message": "맞춤템 조회 성공",
                                                      "result": [
                                                        {
                                                          "title": "신분증",
                                                          "description": "공식 안내에 있는 준비물이에요."
                                                        },
                                                        {
                                                          "title": "편한 신발",
                                                          "description": "많이 걷는 일정이에요."
                                                        }
                                                      ]
                                                    }
                                                    """
                                    ),
                                    @ExampleObject(
                                            name = "맞춤템 없음",
                                            value = """
                                                    {
                                                      "isSuccess": true,
                                                      "code": "MISSION200_5",
                                                      "message": "맞춤템 조회 성공",
                                                      "result": []
                                                    }
                                                    """
                                    )
                            }
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "400",
                    description = "missionId 형식 오류(COMMON400_1)",
                    content = @Content(
                            mediaType = "application/json",
                            examples = @ExampleObject(value = """
                                    {
                                      "isSuccess": false,
                                      "code": "COMMON400_1",
                                      "message": "잘못된 요청입니다.",
                                      "result": null
                                    }
                                    """)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "401",
                    description = "인증 실패 - 토큰 미삽입(COMMON401_1) / 유효하지 않은 토큰(AUTH401_1) / 토큰 만료(AUTH401_2)",
                    content = @Content(
                            mediaType = "application/json",
                            examples = {
                                    @ExampleObject(
                                            name = "토큰 미삽입",
                                            value = """
                                                    {
                                                      "isSuccess": false,
                                                      "code": "COMMON401_1",
                                                      "message": "인증이 필요합니다.",
                                                      "result": null
                                                    }
                                                    """
                                    ),
                                    @ExampleObject(
                                            name = "유효하지 않은 토큰",
                                            value = """
                                                    {
                                                      "isSuccess": false,
                                                      "code": "AUTH401_1",
                                                      "message": "유효하지 않은 토큰입니다.",
                                                      "result": null
                                                    }
                                                    """
                                    ),
                                    @ExampleObject(
                                            name = "토큰 만료",
                                            value = """
                                                    {
                                                      "isSuccess": false,
                                                      "code": "AUTH401_2",
                                                      "message": "토큰이 만료되었습니다.",
                                                      "result": null
                                                    }
                                                    """
                                    )
                            }
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "404",
                    description = "없는 미션이거나 노출할 수 없는 상태(MISSION404_1)",
                    content = @Content(
                            mediaType = "application/json",
                            examples = @ExampleObject(value = """
                                    {
                                      "isSuccess": false,
                                      "code": "MISSION404_1",
                                      "message": "존재하지 않는 미션입니다.",
                                      "result": null
                                    }
                                    """)
                    )
            )
    })
    ApiResponse<List<MissionResDTO.ChecklistItem>> getEssentials(
            @Parameter(description = "미션 ID", example = "130") Long missionId
    );

    @Operation(
            summary = "주간 미션 조회 API",
            description = """
                    # 주간 미션 조회
                    가족 구성원 전체의 취향을 반영하여 미리 계산하고 저장한 추천 미션을 조회합니다.

                    ## 요청 형식
                    - **Header**
                        - Authorization: Bearer {Access_Token}

                    ## 동작 방식
                    1. Access Token을 검증하여 로그인한 회원의 memberId를 확인합니다.
                    2. memberId를 통해 탈퇴하지 않은 회원을 조회합니다.
                    3. 조회한 회원이 속한 가족 정보를 확인합니다. 가족공간에 속하지 않았으면 404(FAMILY404_1)입니다.
                    4. 해당 가족의 이번 주(현재 기간) 추천 미션 1개를 조회하고, 연결된 Mission 정보를 응답으로 변환합니다.
                    5. 이번 주 추천 미션이 아직 없으면 result는 null입니다.

                    ## 추천 근거
                    - 매주 월요일 0시 5분에 이번 주 미션을 고를 때, 추천 점수 상위 20개 미션과 최근 90일 '오늘의 질문' 답변(어제 질문까지)을 견줘 봅니다.
                    - 답변 내용과 이어지는 미션이 있으면 상위 20개 안에서는 점수와 관계없이 그 미션을 먼저 고르고, 그 답변을 추천 근거로 남깁니다. 최근 4주 안에 근거로 쓴 질문의 답변은 다시 쓰지 않습니다.
                    - 이어지는 미션이 없으면 추천 점수 1위 미션을 근거 없이 고릅니다.
                    - 주중에 미션이 취소·종료되어 다른 미션으로 바뀌면 근거 없이 바뀝니다.

                    ## 값 규칙
                    - recommendationReason은 추천 근거가 된 가족 답변이 있으면 마마가 "한강 보면서 천천히 걷기"라고 답해서 추천했어요 처럼 만듭니다. 답변은 20자가 넘으면 줄이고 '…'를 붙입니다.
                    - 근거 답변이 없거나 답변한 구성원이 탈퇴했으면 미션에 저장된 추천 문구를 내려주고, 그것도 없으면 null입니다.
                    """
    )
    @ApiResponses(value = {
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "조회 성공",
                    content = @Content(
                            mediaType = "application/json",
                            examples = {
                                    @ExampleObject(
                                            name = "추천 미션 있음",
                                            value = """
                                                    {
                                                      "isSuccess": true,
                                                      "code": "MISSION200_3",
                                                      "message": "주간 미션 조회 성공",
                                                      "result": {
                                                        "missionId": 1,
                                                        "title": "가족과 함께 산책하기",
                                                        "description": "가족과 함께 가까운 공원을 산책해 보세요.",
                                                        "category": "OUTDOOR",
                                                        "imageUrl": "https://example.com/mission1.png",
                                                        "recommendationReason": "마마가 \\"한강 보면서 천천히 걷기\\"라고 답해서 추천했어요",
                                                        "score": 0.9234567890
                                                      }
                                                    }
                                                    """
                                    ),
                                    @ExampleObject(
                                            name = "이번 주 추천 없음",
                                            value = """
                                                    {
                                                      "isSuccess": true,
                                                      "code": "MISSION200_3",
                                                      "message": "주간 미션 조회 성공",
                                                      "result": null
                                                    }
                                                    """
                                    )
                            }
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "401",
                    description = "인증 실패 (Authorization 헤더 누락, 유효하지 않은 토큰, 만료된 토큰)",
                    content = @Content(
                            mediaType = "application/json",
                            examples = {
                                    @ExampleObject(
                                            name = "Authorization 헤더 없음",
                                            value = """
                                            {
                                                "isSuccess": false,
                                                "code": "COMMON401_1",
                                                "message": "인증이 필요합니다.",
                                                "result": null
                                            }
                                            """
                                    ),
                                    @ExampleObject(
                                            name = "위조·형식 오류·refresh 토큰 사용",
                                            value = """
                                            {
                                                "isSuccess": false,
                                                "code": "AUTH401_1",
                                                "message": "유효하지 않은 토큰입니다.",
                                                "result": null
                                            }
                                            """
                                    ),
                                    @ExampleObject(
                                            name = "accessToken 만료",
                                            value = """
                                            {
                                                "isSuccess": false,
                                                "code": "AUTH401_2",
                                                "message": "토큰이 만료되었습니다.",
                                                "result": null
                                            }
                                            """
                                    )
                            }
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "404",
                    description = "회원이 없음(MEMBER404_1) / 가족공간에 속하지 않음(FAMILY404_1)",
                    content = @Content(
                            mediaType = "application/json",
                            examples = {
                                    @ExampleObject(
                                            name = "memberId에 해당하는 회원 없음",
                                            value = """
                                                    {
                                                        "isSuccess": false,
                                                        "code": "MEMBER404_1",
                                                        "message": "존재하지 않는 회원입니다.",
                                                        "result": null
                                                    }
                                            """
                                    ),
                                    @ExampleObject(
                                            name = "가족공간에 속하지 않은 회원",
                                            value = """
                                                    {
                                                        "isSuccess": false,
                                                        "code": "FAMILY404_1",
                                                        "message": "존재하지 않는 가족입니다.",
                                                        "result": null
                                                    }
                                            """
                                    )
                            }
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "500",
                    description = "서버 오류",
                    content = @Content(
                            mediaType = "application/json",
                            examples = @ExampleObject(value = """
                                    {
                                        "isSuccess": false,
                                        "code": "COMMON500_1",
                                        "message": "서버 내부 오류가 발생했습니다.",
                                        "result": null
                                    }
                                    """
                            )
                    )
            )
    })
    ApiResponse<MissionResDTO.Recommendation> getRecommendations(@Parameter(hidden = true) @AuthenticationPrincipal Long memberId);
}
