package com.rashid.helpdesk.service.ticket;

import com.rashid.helpdesk.common.Caller;
import com.rashid.helpdesk.dto.PageResponse;
import com.rashid.helpdesk.dto.TicketCreateRequest;
import com.rashid.helpdesk.dto.TicketFilter;
import com.rashid.helpdesk.dto.TicketResponse;
import com.rashid.helpdesk.enums.TicketStatus;

import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Pageable;

public interface TicketService {

    TicketResponse create(UUID tenantId, UUID createdByUserId, TicketCreateRequest request);

    TicketResponse assign(UUID tenantId, UUID ticketId, UUID agentUserId, Long expectedVersion);

    TicketResponse updateStatus(UUID tenantId, UUID ticketId, TicketStatus status, Long expectedVersion);
    
    PageResponse<TicketResponse> search(Caller caller, TicketFilter filter, Pageable pageable);

    TicketResponse get(Caller caller, UUID ticketId);
}