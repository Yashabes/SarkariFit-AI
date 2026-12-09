package com.sarkarifit.user.service;

import com.sarkarifit.common.api.PageResponse;
import com.sarkarifit.common.exception.ResourceNotFoundException;
import com.sarkarifit.user.dto.UserSummaryResponse;
import com.sarkarifit.user.entity.UserEntity;
import com.sarkarifit.user.repository.UserRepository;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Read-focused user service providing safe user projections without exposing credentials.
 */
@Service
@Transactional(readOnly = true)
public class UserService {

    private final UserRepository userRepository;

    public UserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    public UserSummaryResponse getUserSummary(UUID userId) {
        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User account was not found."));
        return UserSummaryResponse.from(user);
    }

    public PageResponse<UserSummaryResponse> listUsers(Pageable pageable) {
        Page<UserSummaryResponse> page = userRepository.findAll(pageable)
                .map(UserSummaryResponse::from);
        return PageResponse.from(page);
    }
}
