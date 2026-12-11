package com.xuelian.edumate.profile;

import com.xuelian.edumate.analysis.ProfileService;
import com.xuelian.edumate.common.ApiResult;
import com.xuelian.edumate.common.Guard;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 学习画像（FR-S-01）。 */
@RestController
@RequestMapping("/api/profile")
public class ProfileController {

    private final ProfileService profileService;
    private final Guard guard;

    public ProfileController(ProfileService profileService, Guard guard) {
        this.profileService = profileService;
        this.guard = guard;
    }

    @GetMapping("/{studentId}")
    public ApiResult profile(@PathVariable long studentId) {
        guard.studentReadable(studentId);
        return ApiResult.ok(profileService.profile(studentId));
    }
}
