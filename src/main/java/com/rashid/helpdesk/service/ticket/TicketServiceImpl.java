package com.rashid.helpdesk.service.ticket;

import com.rashid.helpdesk.common.BadRequestException;
import com.rashid.helpdesk.common.Caller;
import com.rashid.helpdesk.common.ConflictException;
import com.rashid.helpdesk.common.NotFoundException;
import com.rashid.helpdesk.dto.PageResponse;
import com.rashid.helpdesk.dto.TicketCreateRequest;
import com.rashid.helpdesk.dto.TicketFilter;
import com.rashid.helpdesk.dto.TicketResponse;
import com.rashid.helpdesk.entity.Tenant;
import com.rashid.helpdesk.entity.Ticket;
import com.rashid.helpdesk.entity.User;
import com.rashid.helpdesk.enums.Role;
import com.rashid.helpdesk.enums.TicketStatus;
import com.rashid.helpdesk.mapper.TicketMapper;
import com.rashid.helpdesk.repository.TenantRepository;
import com.rashid.helpdesk.repository.TicketRepository;
import com.rashid.helpdesk.repository.TicketSpecifications;
import com.rashid.helpdesk.repository.UserRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class TicketServiceImpl implements TicketService {

    private final TicketRepository ticketRepository;
    private final TenantRepository tenantRepository;
    private final UserRepository userRepository;
    private final TicketMapper ticketMapper;

    @Override
    @Transactional
    public TicketResponse create(UUID tenantId, UUID createdByUserId, TicketCreateRequest request) {
        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new NotFoundException("Tenant not found"));

        User createdBy = userRepository.findById(createdByUserId)
                .orElseThrow(() -> new NotFoundException("User not found"));

        Ticket ticket = Ticket.builder()
                .tenant(tenant)
                .subject(request.subject())
                .description(request.description())
                .priority(request.priority())
                .status(TicketStatus.OPEN)
                .createdBy(createdBy)
                .build();

        ticket = ticketRepository.save(ticket);
        return ticketMapper.toResponse(ticket);
    }

    @Override
    @Transactional(readOnly = true)
    public TicketResponse get(Caller caller, UUID ticketId) {
        // A ticket the caller may not see is reported as not found, the same as a missing one.
        Ticket ticket = ticketRepository.findOne(TicketSpecifications.visibleById(caller, ticketId))
                .orElseThrow(() -> new NotFoundException("Ticket not found"));
        return ticketMapper.toResponse(ticket);
    }

    @Override
    @Transactional
    public TicketResponse assign(UUID tenantId, UUID ticketId, UUID agentUserId, Long expectedVersion) {
        Ticket ticket = findTicketOrThrow(tenantId, ticketId);
        checkVersion(ticket, expectedVersion);

        User agent = userRepository.findByIdAndTenantId(agentUserId, tenantId)
                .orElseThrow(() -> new NotFoundException("Agent not found"));

        if (agent.getRole() != Role.AGENT && agent.getRole() != Role.ADMIN) {
            throw new BadRequestException("Only agents and admins can be assigned to tickets");
        }

        ticket.setAssignedAgent(agent);
        // Flush now, so the response carries the bumped version and the real updatedAt.
        return ticketMapper.toResponse(ticketRepository.saveAndFlush(ticket));
    }

    @Override
    @Transactional
    public TicketResponse updateStatus(UUID tenantId, UUID ticketId, TicketStatus status, Long expectedVersion) {
        Ticket ticket = findTicketOrThrow(tenantId, ticketId);
        checkVersion(ticket, expectedVersion);

        ticket.setStatus(status);
        return ticketMapper.toResponse(ticketRepository.saveAndFlush(ticket));
    }

    private void checkVersion(Ticket ticket, Long expectedVersion) {
        if (!Objects.equals(ticket.getVersion(), expectedVersion)) {
            throw new ConflictException("The ticket was modified by someone else. Reload it and try again");
        }
    }

    private Ticket findTicketOrThrow(UUID tenantId, UUID ticketId) {
        return ticketRepository.findByIdAndTenantId(ticketId, tenantId)
                .orElseThrow(() -> new NotFoundException("Ticket not found"));
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<TicketResponse> search(Caller caller, TicketFilter filter, Pageable pageable) {
        Page<Ticket> page = ticketRepository.findAll(
                TicketSpecifications.matching(caller, filter), pageable);
        return PageResponse.from(page.map(ticketMapper::toResponse));
    }
}
