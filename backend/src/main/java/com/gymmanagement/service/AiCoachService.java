package com.gymmanagement.service;

import com.gymmanagement.dto.request.AiCoachChatRequest;
import com.gymmanagement.dto.response.AiCoachChatResponse;
import com.gymmanagement.dto.response.ChatMessageResponse;
import com.gymmanagement.dto.response.PageResponse;
import com.gymmanagement.entity.Booking;
import com.gymmanagement.entity.ChatMessage;
import com.gymmanagement.entity.GymPackage;
import com.gymmanagement.entity.Member;
import com.gymmanagement.entity.Membership;
import com.gymmanagement.entity.Schedule;
import com.gymmanagement.entity.Trainer;
import com.gymmanagement.entity.User;
import com.gymmanagement.enums.BookingStatus;
import com.gymmanagement.enums.ChatSender;
import com.gymmanagement.enums.PackageStatus;
import com.gymmanagement.enums.ScheduleStatus;
import com.gymmanagement.enums.TrainerStatus;
import com.gymmanagement.exception.ResourceNotFoundException;
import com.gymmanagement.repository.BookingRepository;
import com.gymmanagement.repository.ChatMessageRepository;
import com.gymmanagement.repository.MemberRepository;
import com.gymmanagement.repository.MembershipRepository;
import com.gymmanagement.repository.PackageRepository;
import com.gymmanagement.repository.ScheduleRepository;
import com.gymmanagement.repository.TrainerRepository;
import com.gymmanagement.repository.UserRepository;
import com.gymmanagement.security.SecurityUtils;
import com.gymmanagement.service.AiKnowledgeRagService.KnowledgeChunk;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class AiCoachService {

    private static final ZoneId APP_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final int RAG_TOP_K = 3;
    private static final int MAX_RECENT_HISTORY = 6;
    private static final int MAX_UPCOMING_SCHEDULES = 8;
    private static final int MAX_ACTIVE_TRAINERS = 8;
    private static final DateTimeFormatter SCHEDULE_FMT = DateTimeFormatter.ofPattern("dd/MM HH:mm");

    private static final List<String> SCHEDULE_OR_PT_KEYWORDS = List.of(
            "lich", "lop", "hlv", "pt", "huan luyen", "trainer", "coach",
            "yoga", "boxing", "hiit", "cardio", "zumba", "pilates", "cycling",
            "group x", "groupx", "khung gio", "gio hoc", "gio tap", "buoi tap",
            "dat cho", "dat lich", "booking", "hom nay", "ngay mai", "tuan nay",
            "phong tap", "studio"
    );

    private static final String SYSTEM_PROMPT_TEMPLATE = """
            Bạn là GymPro AI Coach – trợ lý tư vấn của phòng tập GymPro.
            QUY TẮC:
            - Trả lời tiếng Việt ngắn gọn, súc tích, đi thẳng vào trọng tâm câu hỏi (ưu tiên gạch đầu dòng ngắn).
            - Bám sát dữ liệu trong [HỘI VIÊN & DB] và [TRI THỨC RAG] bên dưới; KHÔNG tự bịa giá gói, lịch lớp, tên HLV hay quy định không có trong dữ liệu (nếu chưa có dữ liệu thì báo rõ và hướng dẫn liên hệ lễ tân).
            - TUYỆT ĐỐI KHÔNG đưa ra chẩn đoán y tế hoặc kê đơn thuốc; nếu đau nhức/chấn thương hãy khuyên dừng tập và gặp bác sĩ.

            [HỘI VIÊN & DB]
            %s
            Gói tập đang mở bán:
            %s%s

            [TRI THỨC RAG]
            %s
            """;

    private final ChatMessageRepository chatMessageRepository;
    private final UserRepository userRepository;
    private final PackageRepository packageRepository;
    private final GeminiClient geminiClient;
    private final AiKnowledgeRagService ragService;
    private final MemberRepository memberRepository;
    private final MembershipRepository membershipRepository;
    private final ScheduleRepository scheduleRepository;
    private final TrainerRepository trainerRepository;
    private final BookingRepository bookingRepository;

    @Autowired
    public AiCoachService(
            ChatMessageRepository chatMessageRepository,
            UserRepository userRepository,
            PackageRepository packageRepository,
            GeminiClient geminiClient,
            AiKnowledgeRagService ragService,
            MemberRepository memberRepository,
            MembershipRepository membershipRepository,
            ScheduleRepository scheduleRepository,
            TrainerRepository trainerRepository,
            BookingRepository bookingRepository
    ) {
        this.chatMessageRepository = chatMessageRepository;
        this.userRepository = userRepository;
        this.packageRepository = packageRepository;
        this.geminiClient = geminiClient;
        this.ragService = ragService;
        this.memberRepository = memberRepository;
        this.membershipRepository = membershipRepository;
        this.scheduleRepository = scheduleRepository;
        this.trainerRepository = trainerRepository;
        this.bookingRepository = bookingRepository;
    }

    public AiCoachService(
            ChatMessageRepository chatMessageRepository,
            UserRepository userRepository,
            PackageRepository packageRepository,
            GeminiClient geminiClient
    ) {
        this(chatMessageRepository, userRepository, packageRepository, geminiClient,
                null, null, null, null, null, null);
    }

    @Transactional
    public AiCoachChatResponse chat(AiCoachChatRequest request) {
        Long userId = SecurityUtils.getCurrentUserId();
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tài khoản"));

        String prompt = request.message().trim();

        List<ChatMessage> recentDesc = chatMessageRepository.findTop20ByUserIdOrderByCreatedAtDesc(userId);
        List<ChatMessage> slicedDesc = recentDesc.size() > MAX_RECENT_HISTORY
                ? recentDesc.subList(0, MAX_RECENT_HISTORY)
                : recentDesc;
        List<ChatMessage> historyAsc = new ArrayList<>(slicedDesc);
        Collections.reverse(historyAsc);

        String systemInstruction = buildRagSystemInstruction(user, prompt);
        String aiReplyText = geminiClient.generateReply(systemInstruction, historyAsc, prompt);

        ChatMessage userMsg = new ChatMessage();
        userMsg.setUser(user);
        userMsg.setSender(ChatSender.USER);
        userMsg.setContent(prompt);
        ChatMessage savedUserMsg = chatMessageRepository.save(userMsg);

        ChatMessage aiMsg = new ChatMessage();
        aiMsg.setUser(user);
        aiMsg.setSender(ChatSender.AI);
        aiMsg.setContent(aiReplyText);
        ChatMessage savedAiMsg = chatMessageRepository.save(aiMsg);

        return new AiCoachChatResponse(
                ChatMessageResponse.from(savedUserMsg),
                ChatMessageResponse.from(savedAiMsg)
        );
    }

    @Transactional(readOnly = true)
    public PageResponse<ChatMessageResponse> getHistory(int page, int size) {
        Long userId = SecurityUtils.getCurrentUserId();
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100));
        Page<ChatMessageResponse> result = chatMessageRepository
                .findByUserIdOrderByCreatedAtDesc(userId, pageable)
                .map(ChatMessageResponse::from);
        return PageResponse.from(result);
    }

    @Transactional
    public void clearHistory() {
        chatMessageRepository.deleteByUserId(SecurityUtils.getCurrentUserId());
    }

    private String buildRagSystemInstruction(User user, String userQuery) {
        LocalDate today = LocalDate.now(APP_ZONE);
        boolean includeScheduleAndPt = isScheduleOrPtRelated(userQuery);

        String memberContext = buildUserAndMemberContext(user, today, includeScheduleAndPt);
        String packageContext = buildActivePackagesContext();

        StringBuilder optionalScheduleAndPtBlock = new StringBuilder();
        if (includeScheduleAndPt) {
            LocalDateTime now = LocalDateTime.now(APP_ZONE);
            optionalScheduleAndPtBlock.append("\nLịch lớp sắp tới:\n")
                    .append(buildUpcomingSchedulesContext(now))
                    .append("\nHLV đang hoạt động:\n")
                    .append(buildActiveTrainersContext());
        }

        String retrievedKnowledge = buildRetrievedKnowledgeContext(userQuery);

        return String.format(
                SYSTEM_PROMPT_TEMPLATE,
                memberContext,
                packageContext,
                optionalScheduleAndPtBlock,
                retrievedKnowledge
        );
    }

    private static boolean isScheduleOrPtRelated(String query) {
        if (!StringUtils.hasText(query)) {
            return false;
        }
        String padded = " " + AiKnowledgeRagService.normalizeUnaccented(query) + " ";
        for (String kw : SCHEDULE_OR_PT_KEYWORDS) {
            if (kw.length() <= 3) {
                if (padded.contains(" " + kw + " ")) {
                    return true;
                }
            } else if (padded.contains(kw)) {
                return true;
            }
        }
        return false;
    }

    private String buildUserAndMemberContext(User user, LocalDate today, boolean includeBookedClasses) {
        StringBuilder sb = new StringBuilder();
        sb.append("- Người dùng: ").append(user.getFullName())
                .append(" (").append(user.getRole() != null ? user.getRole().name() : "MEMBER").append(")");

        if (memberRepository == null || user.getId() == null) {
            return sb.toString();
        }

        Optional<Member> memberOpt = memberRepository.findByUserIdWithUser(user.getId());
        if (memberOpt.isEmpty()) {
            return sb.toString();
        }

        Member member = memberOpt.get();
        sb.append(" | Mã HV: ").append(member.getMemberCode());
        if (member.getHeightCm() != null && member.getWeightKg() != null
                && member.getHeightCm().compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal heightM = member.getHeightCm().divide(new BigDecimal("100"), 4, RoundingMode.HALF_UP);
            BigDecimal bmi = member.getWeightKg().divide(heightM.multiply(heightM), 1, RoundingMode.HALF_UP);
            sb.append(" | Cao ").append(member.getHeightCm().stripTrailingZeros().toPlainString()).append("cm, nặng ")
                    .append(member.getWeightKg().stripTrailingZeros().toPlainString()).append("kg (BMI ")
                    .append(bmi.toPlainString()).append(")");
        }

        if (membershipRepository != null && member.getId() != null) {
            List<Membership> activeNow = membershipRepository.findActiveByMemberId(member.getId(), today);
            if (!activeNow.isEmpty()) {
                Membership cur = activeNow.getFirst();
                sb.append("\n- Gói ACTIVE hiện tại: ").append(cur.getPackageName())
                        .append(" (").append(cur.getStartDate()).append(" -> ").append(cur.getEndDate()).append(")");
            } else {
                sb.append("\n- Gói ACTIVE hiện tại: Chưa có gói đang hiệu lực.");
            }
        }

        if (includeBookedClasses && bookingRepository != null && member.getId() != null) {
            Page<Booking> bookedPage = bookingRepository.searchBookings(
                    null, member.getId(), null, BookingStatus.BOOKED,
                    PageRequest.of(0, 4, Sort.by(Sort.Direction.DESC, "createdAt")));
            if (bookedPage != null && !bookedPage.isEmpty()) {
                String bookedText = bookedPage.getContent().stream()
                        .filter(b -> b.getSchedule() != null && b.getSchedule().getStartTime() != null)
                        .map(b -> b.getSchedule().getTitle() + " (" + b.getSchedule().getStartTime().format(SCHEDULE_FMT) + ")")
                        .collect(Collectors.joining("; "));
                if (StringUtils.hasText(bookedText)) {
                    sb.append("\n- Lớp đã đặt: ").append(bookedText);
                }
            }
        }

        return sb.toString();
    }

    private String buildActivePackagesContext() {
        Page<GymPackage> page = packageRepository.searchPackages(null, PackageStatus.ACTIVE, null, PageRequest.of(0, 12));
        List<GymPackage> activePackages = page != null ? page.getContent() : List.of();
        if (activePackages.isEmpty()) {
            return "(Chưa có gói tập mở bán)";
        }
        return activePackages.stream()
                .map(p -> {
                    long priceVnd = p.getPrice() != null ? p.getPrice().setScale(0, RoundingMode.HALF_UP).longValue() : 0L;
                    String perks = (p.isAllowSauna() ? ", Sauna" : "")
                            + (p.isAllowGuests() ? ", dẫn khách" : "");
                    return String.format("- %s (%s): %,d VND / %s ngày, PT: %d buổi%s",
                            p.getName(),
                            p.getCode(),
                            priceVnd,
                            p.getDurationDays() != null ? p.getDurationDays() : "N/A",
                            p.getPtSessionsIncluded() != null ? p.getPtSessionsIncluded() : 0,
                            perks);
                })
                .collect(Collectors.joining("\n"));
    }

    private String buildUpcomingSchedulesContext(LocalDateTime now) {
        if (scheduleRepository == null) {
            return "(Chưa có dữ liệu lịch lớp)";
        }
        Page<Schedule> page = scheduleRepository.searchSchedules(
                null, null, null, ScheduleStatus.SCHEDULED, now, null,
                PageRequest.of(0, MAX_UPCOMING_SCHEDULES, Sort.by(Sort.Direction.ASC, "startTime")));
        List<Schedule> schedules = page != null ? page.getContent() : List.of();
        if (schedules.isEmpty()) {
            return "(Chưa có lớp sắp diễn ra)";
        }
        return schedules.stream()
                .map(s -> {
                    int cap = s.getCapacity() != null ? s.getCapacity() : 0;
                    int booked = s.getBookedCount() != null ? s.getBookedCount() : 0;
                    int remaining = Math.max(0, cap - booked);
                    String trainerName = s.getTrainer() != null ? s.getTrainer().getFullName() : "Chưa gán HLV";
                    String roomName = s.getRoom() != null ? s.getRoom().getName() : "Phòng tập";
                    return String.format("- %s: %s tại %s, HLV %s, trống %d/%d",
                            s.getTitle(),
                            s.getStartTime() != null ? s.getStartTime().format(SCHEDULE_FMT) : "",
                            roomName,
                            trainerName,
                            remaining,
                            cap);
                })
                .collect(Collectors.joining("\n"));
    }

    private String buildActiveTrainersContext() {
        if (trainerRepository == null) {
            return "(Chưa có dữ liệu HLV)";
        }
        Page<Trainer> page = trainerRepository.searchTrainers(
                null, null, TrainerStatus.ACTIVE, PageRequest.of(0, MAX_ACTIVE_TRAINERS));
        List<Trainer> trainers = page != null ? page.getContent() : List.of();
        if (trainers.isEmpty()) {
            return "(Chưa có HLV hoạt động)";
        }
        return trainers.stream()
                .map(t -> String.format("- HLV %s: %s (%d năm KN)",
                        t.getFullName(),
                        StringUtils.hasText(t.getSpecialties()) ? t.getSpecialties().replace("\n", ", ") : "Thể hình",
                        t.getExperienceYears() != null ? t.getExperienceYears() : 0))
                .collect(Collectors.joining("\n"));
    }

    private String buildRetrievedKnowledgeContext(String userQuery) {
        if (ragService == null) {
            return "(Chưa nạp tài liệu RAG)";
        }
        List<KnowledgeChunk> topChunks = ragService.retrieveTopK(userQuery, RAG_TOP_K);
        if (topChunks.isEmpty()) {
            return "(Không có đoạn tài liệu liên quan)";
        }
        return topChunks.stream()
                .map(c -> "[" + c.title() + "]\n" + c.content())
                .collect(Collectors.joining("\n\n"));
    }
}
