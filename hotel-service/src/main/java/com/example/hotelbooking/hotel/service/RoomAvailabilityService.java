package com.example.hotelbooking.hotel.service;

import com.example.hotelbooking.hotel.internal.dto.ConfirmAvailabilityRequest;
import com.example.hotelbooking.hotel.internal.dto.RoomActionResponse;

public interface RoomAvailabilityService {

    RoomActionResponse confirmAvailability(Long roomId, String requestId, ConfirmAvailabilityRequest request);

    RoomActionResponse commit(Long roomId, String requestId);

    void release(Long roomId, String requestId);
}
