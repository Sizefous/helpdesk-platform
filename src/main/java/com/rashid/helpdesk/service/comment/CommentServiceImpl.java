package com.rashid.helpdesk.service.comment;

import com.rashid.helpdesk.common.BadRequestException;
import com.rashid.helpdesk.common.Caller;
import com.rashid.helpdesk.common.NotFoundException;
import com.rashid.helpdesk.dto.CommentCreateRequest;
import com.rashid.helpdesk.dto.CommentResponse;
import com.rashid.helpdesk.entity.Comment;
import com.rashid.helpdesk.entity.Ticket;
import com.rashid.helpdesk.entity.User;
import com.rashid.helpdesk.mapper.CommentMapper;
import com.rashid.helpdesk.repository.CommentRepository;
import com.rashid.helpdesk.repository.TicketRepository;
import com.rashid.helpdesk.repository.TicketSpecifications;
import com.rashid.helpdesk.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CommentServiceImpl implements CommentService {

    private final CommentRepository commentRepository;
    private final TicketRepository ticketRepository;
    private final UserRepository userRepository;
    private final CommentMapper commentMapper;

        @Override
    @Transactional
    public CommentResponse addComment(Caller caller, UUID ticketId, CommentCreateRequest request) {
        Ticket ticket = findVisibleTicket(caller, ticketId);

        if (caller.isCustomer() && request.internal()) {
            throw new BadRequestException("Customers cannot post internal notes");
        }

        User author = userRepository.findByIdAndTenantId(caller.userId(), caller.tenantId())
                .orElseThrow(() -> new NotFoundException("User not found"));

        Comment comment = Comment.builder()
                .ticket(ticket)
                .author(author)
                .body(request.body())
                .internal(request.internal())
                .build();

        comment = commentRepository.save(comment);
        return commentMapper.toResponse(comment);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CommentResponse> listForTicket(Caller caller, UUID ticketId) {
        findVisibleTicket(caller, ticketId);

        List<Comment> comments = caller.isCustomer()
                ? commentRepository.findByTicketIdAndInternalFalseOrderByCreatedAtAsc(ticketId)
                : commentRepository.findByTicketIdOrderByCreatedAtAsc(ticketId);

        return comments.stream().map(commentMapper::toResponse).toList();
    }

    // Same rule as the ticket endpoints: a ticket the caller may not see is reported as not found.
    private Ticket findVisibleTicket(Caller caller, UUID ticketId) {
        return ticketRepository.findOne(TicketSpecifications.visibleById(caller, ticketId))
                .orElseThrow(() -> new NotFoundException("Ticket not found"));
    }
}