package com.backlog.backend.service;

public interface LoginRateLimitService {

    void checkAllowed(String username, String ipAddress);

}
