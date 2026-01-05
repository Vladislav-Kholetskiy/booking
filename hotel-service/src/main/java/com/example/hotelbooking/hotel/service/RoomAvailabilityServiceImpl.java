package com.example.hotelbooking.hotel.service;

import com.example.hotelbooking.hotel.internal.dto.ConfirmAvailabilityRequest;
import com.example.hotelbooking.hotel.internal.dto.RoomActionResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class RoomAvailabilityServiceImpl implements RoomAvailabilityService {

    private final RoomAvailabilityValidator validator;
    private final RoomHoldWorkflow workflow;

    @Override
    public RoomActionResponse confirmAvailability(Long roomId, String requestId, ConfirmAvailabilityRequest request) {
        validator.requireRequestId(requestId);
        validator.validateDates(request);
        return workflow.confirmAvailability(roomId, requestId, request);
    }

    @Override
    public RoomActionResponse commit(Long roomId, String requestId) {
        validator.requireRequestId(requestId);
        return workflow.commit(roomId, requestId);
    }

    @Override
    public void release(Long roomId, String requestId) {
        validator.requireRequestId(requestId);
        workflow.release(roomId, requestId);
    }
}
