package com.example.employee_service_mama.service;

import com.example.employee_service_mama.model.Attendance;
import com.example.employee_service_mama.model.Users;
import com.example.employee_service_mama.repository.AttendanceRepository;
import com.example.employee_service_mama.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class AttendanceService {

    private final AttendanceRepository attendanceRepository;
    private final UserRepository userRepository;

    private final LocalTime LOGIN_START = LocalTime.of(9, 0);
    private final LocalTime FULL_PRESENT_LIMIT = LocalTime.of(9, 5);
    private final LocalTime AUTO_LOGOUT_TIME = LocalTime.of(18, 30);
    private final LocalTime HALF_DAY_CUT_OFF = LocalTime.of(13, 0); // 1:00 PM

    private final int FULL_DAY_HOURS = 9;
    private final int MIN_HOURS = 5;

    private boolean isWeekend(LocalDate date) {
        return date.getDayOfWeek().name().equals("SATURDAY") ||
                date.getDayOfWeek().name().equals("SUNDAY");
    }

    private long workedHours(LocalTime login, LocalTime logout) {
        return Duration.between(login, logout).toHours();
    }

    // LOGIN
    public String login(Integer userId) {
        Users user = userRepository.findById(userId)
                .orElseThrow(() -> new RuntimeException("User Not Found"));

        LocalDate today = LocalDate.now();
        LocalTime now = LocalTime.now();

        if (isWeekend(today)) return "Weekend — Login not allowed";
        if (now.isBefore(LOGIN_START)) return "Login not allowed before 9:00 AM";

        if (attendanceRepository.findByUserIdAndDate(userId, today) != null)
            return "Already logged in today";

        Attendance attendance = Attendance.builder()
                .user(user)
                .empid(user.getEmpid())
                .date(today)
                .loginTime(now)
                .status("PRESENT") // finalised later in logout or auto logout
                .remarks("Login Recorded")
                .build();

        attendanceRepository.save(attendance);
        return "Login Successful";
    }

    // LOGOUT
    public String logout(Integer userId) {
        LocalDate today = LocalDate.now();
        LocalTime now = LocalTime.now();

        if (isWeekend(today)) return "Weekend — Logout not needed";

        Attendance att = attendanceRepository.findByUserIdAndDate(userId, today);
        if (att == null) return "You did not login today";

        att.setLogoutTime(now);

        long hours = workedHours(att.getLoginTime(), now);

        if (hours < MIN_HOURS) {
            att.setStatus("ABSENT");
        } else {
            if (att.getLoginTime().isAfter(FULL_PRESENT_LIMIT)) {
                att.setStatus("HALF_DAY");
            } else {
                att.setStatus(hours >= FULL_DAY_HOURS ? "PRESENT" : "HALF_DAY");
            }
        }

        att.setRemarks("Logout — Worked: " + hours + " Hrs | " + att.getStatus());
        attendanceRepository.save(att);

        return "Logout Updated: " + att.getStatus();
    }

    // 1:05 PM — AUTO ABSENT RULE (IF NO LOGIN BEFORE 1 PM)
    @Scheduled(cron = "0 5 13 * * MON-FRI")
    public void autoAbsentAfter1PM() {
        LocalDate today = LocalDate.now();
        if (isWeekend(today)) return;

        List<Users> users = userRepository.findAll();

        for (Users user : users) {
            Attendance att = attendanceRepository.findByUserIdAndDate(user.getId(), today);

            if (att == null) { // No login before 1 PM
                Attendance a = Attendance.builder()
                        .user(user)
                        .empid(user.getEmpid())
                        .date(today)
                        .status("ABSENT")
                        .remarks("Auto Absent — No Login Before 1 PM")
                        .build();
                attendanceRepository.save(a);
            }
        }
    }

    // 6:30 PM — AUTO LOGOUT RULE
    @Scheduled(cron = "0 30 18 * * MON-FRI")
    public void autoLogoutForForgotUsers() {
        LocalDate today = LocalDate.now();
        if (isWeekend(today)) return;

        List<Users> users = userRepository.findAll();

        for (Users user : users) {
            Attendance att = attendanceRepository.findByUserIdAndDate(user.getId(), today);

            if (att != null && att.getLoginTime() != null && att.getLogoutTime() == null) {

                att.setLogoutTime(AUTO_LOGOUT_TIME);

                long hours = workedHours(att.getLoginTime(), AUTO_LOGOUT_TIME);

                if (hours < MIN_HOURS) {
                    att.setStatus("ABSENT");
                    att.setRemarks("Auto Absent — Less than 5 Hours");
                } else {
                    att.setStatus(att.getLoginTime().isAfter(FULL_PRESENT_LIMIT) ? "HALF_DAY" : "HALF_DAY");
                    att.setRemarks("Auto Logout — Half Day (Forgot Logout)");
                }

                attendanceRepository.save(att);
            }
        }
    }

    // SANDWICH POLICY
    @Scheduled(cron = "0 10 0 * * *")
    public void sandwichPolicyFix() {
        LocalDate today = LocalDate.now();
        List<Users> users = userRepository.findAll();

        if (today.getDayOfWeek().name().equals("SATURDAY") ||
                today.getDayOfWeek().name().equals("SUNDAY")) {

            LocalDate friday = today.getDayOfWeek().name().equals("SATURDAY")
                    ? today.minusDays(1)
                    : today.minusDays(2);

            for (Users user : users) {
                Attendance fri = attendanceRepository.findByUserIdAndDate(user.getId(), friday);
                if (fri != null && "ABSENT".equals(fri.getStatus())) {
                    markAbsentIfMissing(user, today);
                }
            }
        }

        if (today.getDayOfWeek().name().equals("MONDAY")) {
            LocalDate sat = today.minusDays(2);
            LocalDate sun = today.minusDays(1);

            for (Users user : users) {
                Attendance mon = attendanceRepository.findByUserIdAndDate(user.getId(), today);
                if (mon != null && "ABSENT".equals(mon.getStatus())) {
                    markAbsentIfMissing(user, sat);
                    markAbsentIfMissing(user, sun);
                }
            }
        }
    }

    private void markAbsentIfMissing(Users user, LocalDate date) {
        if (attendanceRepository.findByUserIdAndDate(user.getId(), date) == null) {
            Attendance a = Attendance.builder()
                    .user(user)
                    .empid(user.getEmpid())
                    .date(date)
                    .status("ABSENT")
                    .remarks("Sandwich Applied")
                    .build();
            attendanceRepository.save(a);
        }
    }

    // REPORT APIS
    public List<Attendance> getAttendanceByUserId(Integer userId) {
        return attendanceRepository.findAttendanceHistory(userId);
    }
    public Attendance getTodayAttendance(Integer userId) {
        return attendanceRepository.findByUserIdAndDate(userId, LocalDate.now());
    }
    public Integer presentdays(Integer userId) { return attendanceRepository.findByPresentDays(userId); }
    public Integer absentdays(Integer userId) { return attendanceRepository.findByAbsentDays(userId); }
    public Integer halfdays(Integer userId) { return attendanceRepository.findByHalfDays(userId); }
    public Integer late(Integer userId) { return attendanceRepository.findLateLoginDays(userId, FULL_PRESENT_LIMIT); }
    public List<Attendance> getAttendancehistory(Integer userId) {
        return attendanceRepository.findAttendanceHistory(userId);
    }


//    public List<Attendance> getAllAttendance(String search, String date) {
//        LocalDate filterDate = null;
//        if (date != null && !date.isBlank()) {
//            try {
//                filterDate = LocalDate.parse(date);
//            } catch (Exception e) {
//                System.out.println("Invalid date: " + date);
//            }
//        }
//
//        String searchText = (search == null || search.isEmpty()) ? null : search;
//
//        // if no filters -> just return everything
//        if (filterDate == null && (searchText == null || searchText.isEmpty())) {
//            return attendanceRepository.findAll();
//        }
//
//        return attendanceRepository.findAllFiltered(searchText, filterDate);
//    }
public List<Attendance> getAllAttendance(String search, String date) {
    String safeDate = (date == null || date.isBlank()) ? null : date;

    String searchText = (search == null || search.isBlank()) ? null : search;

    if (safeDate == null && searchText == null)
        return attendanceRepository.findAll();

    return attendanceRepository.findAllFiltered(searchText, safeDate);
}

}
