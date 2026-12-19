package com.kiri.server.domain.term.service;

import com.kiri.server.domain.member.entity.Member;
import com.kiri.server.domain.member.exception.MemberException;
import com.kiri.server.domain.member.exception.code.MemberErrorCode;
import com.kiri.server.domain.member.repository.MemberRepository;
import com.kiri.server.domain.term.converter.TermConverter;
import com.kiri.server.domain.term.dto.TermReqDTO;
import com.kiri.server.domain.term.dto.TermResDTO;
import com.kiri.server.domain.term.entity.MemberTerm;
import com.kiri.server.domain.term.entity.Term;
import com.kiri.server.domain.term.exception.TermException;
import com.kiri.server.domain.term.exception.code.TermErrorCode;
import com.kiri.server.domain.term.repository.MemberTermRepository;
import com.kiri.server.domain.term.repository.TermRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class TermService {

    private final MemberRepository memberRepository;
    private final TermRepository termRepository;
    private final MemberTermRepository memberTermRepository;

    @Transactional(readOnly = true)
    public List<TermResDTO.Info> getTerms() {

        return termRepository.findAllByOrderByIdAsc().stream()
                .map(TermConverter::toInfo)
                .toList();
    }

    @Transactional
    public void agree(Long memberId, TermReqDTO.Agree request) {

        // 탈퇴도 회원 행을 잠그고 약관 기록을 지우므로, 같은 잠금을 잡아 탈퇴와 순서대로 처리한다.
        // 잠금을 얻은 시점에 이미 탈퇴했다면 지워진 약관 기록을 upsert가 다시 만들지 않도록 막는다.
        Member member = memberRepository.findByIdForUpdate(memberId)
                .orElseThrow(() -> new MemberException(MemberErrorCode.NOT_FOUND));
        if (member.isWithdrawn()) {
            throw new MemberException(MemberErrorCode.NOT_FOUND);
        }

        List<TermReqDTO.Agreement> agreements =
                (request == null || request.agreements() == null) ? List.of() : request.agreements();

        Map<Long, Boolean> requested = new HashMap<>();
        for (TermReqDTO.Agreement agreement : agreements) {
            requested.put(agreement.termId(), Boolean.TRUE.equals(agreement.isAgreed()));
        }

        List<Term> terms = termRepository.findAllByOrderByIdAsc();
        Map<Long, Term> termMap = terms.stream()
                .collect(Collectors.toMap(Term::getId, term -> term));

        validateTermsExist(requested.keySet(), termMap);
        validateRequiredAgreed(terms, requested);

        saveAgreements(memberId, requested, terms);
    }

    private void validateTermsExist(Set<Long> requestedTermIds, Map<Long, Term> termMap) {

        for (Long termId : requestedTermIds) {
            if (termId == null || !termMap.containsKey(termId)) {
                throw new TermException(TermErrorCode.NOT_FOUND);
            }
        }
    }

    private void validateRequiredAgreed(List<Term> terms, Map<Long, Boolean> requested) {

        for (Term term : terms) {
            if (Boolean.TRUE.equals(term.getIsRequired())
                    && !Boolean.TRUE.equals(requested.get(term.getId()))) {
                throw new TermException(TermErrorCode.REQUIRED_NOT_AGREED);
            }
        }
    }


    // 조회 후 저장하면 동시 요청끼리 둘 다 "없음"으로 보고 저장하다 유니크 제약에 막히므로, 약관마다 upsert 한 번으로 처리
    // 약관 ID 순서(terms 정렬 순)로 처리해 같은 회원의 동시 요청끼리 행 잠금 순서가 엇갈리지 않게 한다
    private void saveAgreements(Long memberId, Map<Long, Boolean> requested, List<Term> terms) {

        LocalDateTime now = LocalDateTime.now();
        for (Term term : terms) {
            Boolean isAgreed = requested.get(term.getId());
            if (isAgreed != null) {
                memberTermRepository.upsertAgreement(memberId, term.getId(), term.getVersion(), isAgreed, now);
            }
        }
    }

    @Transactional(readOnly = true)
    public TermResDTO.AgreementStatus getAgreementStatus(Long memberId) {

        Member member = memberRepository.findById(memberId)
                .orElseThrow(() -> new MemberException(MemberErrorCode.NOT_FOUND));

        boolean termsAgreed = memberTermRepository.areAllRequiredTermsAgreed(memberId);

        Map<Long, MemberTerm> memberTermMap = memberTermRepository.findAllByMember(member).stream()
                .collect(Collectors.toMap(
                        memberTerm -> memberTerm.getTerm().getId(),
                        memberTerm -> memberTerm,
                        (first, second) -> first));


        List<TermResDTO.AgreementInfo> agreements = termRepository.findAllByOrderByIdAsc().stream()
                .map(term -> {
                    MemberTerm memberTerm = memberTermMap.get(term.getId());
                    boolean isAgreed = memberTerm != null && memberTerm.isAgreedTo(term);
                    return TermConverter.toAgreementInfo(term.getId(), isAgreed);
                })
                .toList();

        return TermConverter.toAgreementStatus(termsAgreed, agreements);
    }
}
