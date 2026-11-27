package com.rashid.helpdesk.service.comment;

import com.rashid.helpdesk.common.NotFoundException;
import com.rashid.helpdesk.dto.CommentCreateRequest;
import com.rashid.helpdesk.dto.CommentResponse;
import com.rashid.helpdesk.entity.Comment;
import com.rashid.helpdesk.entity.Tenant;
import com.rashid.helpdesk.entity.Ticket;
import com.rashid.helpdesk.entity.User;
import com.rashid.helpdesk.enums.Role;
import com.rashid.helpdesk.mapper.CommentMapper;
import com.rashid.helpdesk.repository.CommentRepository;
import com.rashid.helpdesk.repository.TicketRepository;
import com.rashid.helpdesk.repository.UserRepository;
import com.rashid.helpdesk.support.TestData;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import com.rashid.helpdesk.common.BadRequestException;
import com.rashid.helpdesk.common.Caller;
import org.mockito.ArgumentMatchers;
import org.springframework.data.jpa.domain.Specification;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CommentServiceImplTest {

    @Mock
    private CommentRepository commentRepository;

    @Mock
    private TicketRepository ticketRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private CommentMapper commentMapper;

    @InjectMocks
    private CommentServiceImpl service;

    private Tenant tenant;
    private User customer;
    private User agent;
    private Ticket ticket;

    private Caller agentCaller;
    private Caller customerCaller;

    @BeforeEach
    void setUp() {
        tenant = TestData.tenant();
        customer = TestData.user(tenant, Role.CUSTOMER);
        agent = TestData.user(tenant, Role.AGENT);
        ticket = TestData.ticket(tenant, customer);
        agentCaller = new Caller(tenant.getId(), agent.getId(), Role.AGENT);
        customerCaller = new Caller(tenant.getId(), customer.getId(), Role.CUSTOMER);
    }

    private Comment comment(User author, String body, boolean internal) {
        return Comment.builder()
                .id(UUID.randomUUID())
                .ticket(ticket)
                .author(author)
                .body(body)
                .internal(internal)
                .createdAt(Instant.now())
                .build();
    }

    private CommentResponse responseFor(Comment c) {
        return new CommentResponse(
                c.getId(), c.getTicket().getId(), c.getAuthor().getId(), c.getAuthor().getFullName(),
                c.getBody(), c.isInternal(), c.getCreatedAt());
    }

       // ---- addComment ----

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void addComment_agent_savesCommentWithCallerAsAuthor(boolean internal) {
        CommentCreateRequest request = new CommentCreateRequest("Looking into it", internal);
        when(ticketRepository.findOne(ArgumentMatchers.<Specification<Ticket>>any())).thenReturn(Optional.of(ticket));
        when(userRepository.findByIdAndTenantId(agent.getId(), tenant.getId())).thenReturn(Optional.of(agent));
        when(commentRepository.save(any(Comment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(commentMapper.toResponse(any(Comment.class))).thenAnswer(inv -> responseFor(inv.getArgument(0)));

        CommentResponse result = service.addComment(agentCaller, ticket.getId(), request);

        ArgumentCaptor<Comment> captor = ArgumentCaptor.forClass(Comment.class);
        verify(commentRepository).save(captor.capture());
        Comment saved = captor.getValue();
        assertThat(saved.getTicket()).isSameAs(ticket);
        assertThat(saved.getAuthor()).isSameAs(agent);
        assertThat(saved.getBody()).isEqualTo("Looking into it");
        assertThat(saved.isInternal()).isEqualTo(internal);
        assertThat(result.internal()).isEqualTo(internal);
    }

    @Test
    void addComment_customerPublicReply_isAllowed() {
        CommentCreateRequest request = new CommentCreateRequest("Any update?", false);
        when(ticketRepository.findOne(ArgumentMatchers.<Specification<Ticket>>any())).thenReturn(Optional.of(ticket));
        when(userRepository.findByIdAndTenantId(customer.getId(), tenant.getId())).thenReturn(Optional.of(customer));
        when(commentRepository.save(any(Comment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(commentMapper.toResponse(any(Comment.class))).thenAnswer(inv -> responseFor(inv.getArgument(0)));

        CommentResponse result = service.addComment(customerCaller, ticket.getId(), request);

        assertThat(result.authorId()).isEqualTo(customer.getId());
        assertThat(result.internal()).isFalse();
    }

    @Test
    void addComment_customerInternalNote_throwsBadRequestAndSavesNothing() {
        CommentCreateRequest request = new CommentCreateRequest("secret", true);
        when(ticketRepository.findOne(ArgumentMatchers.<Specification<Ticket>>any())).thenReturn(Optional.of(ticket));

        assertThatThrownBy(() -> service.addComment(customerCaller, ticket.getId(), request))
                .isInstanceOf(BadRequestException.class);

        verify(commentRepository, never()).save(any());
        verifyNoInteractions(userRepository);
    }

    @Test
    void addComment_ticketNotVisible_throwsNotFoundAndTouchesNothingElse() {
        CommentCreateRequest request = new CommentCreateRequest("hello", false);
        when(ticketRepository.findOne(ArgumentMatchers.<Specification<Ticket>>any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.addComment(customerCaller, ticket.getId(), request))
                .isInstanceOf(NotFoundException.class);

        verifyNoInteractions(userRepository, commentRepository);
    }

    @Test
    void addComment_unknownAuthor_throwsNotFoundAndSavesNothing() {
        CommentCreateRequest request = new CommentCreateRequest("hello", false);
        when(ticketRepository.findOne(ArgumentMatchers.<Specification<Ticket>>any())).thenReturn(Optional.of(ticket));
        when(userRepository.findByIdAndTenantId(agent.getId(), tenant.getId())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.addComment(agentCaller, ticket.getId(), request))
                .isInstanceOf(NotFoundException.class);

        verify(commentRepository, never()).save(any());
    }

    // ---- listForTicket ----

    @Test
    void listForTicket_agent_returnsAllCommentsIncludingInternalNotes() {
        Comment publicReply = comment(customer, "It is broken", false);
        Comment internalNote = comment(agent, "Investigating", true);
        when(ticketRepository.findOne(ArgumentMatchers.<Specification<Ticket>>any())).thenReturn(Optional.of(ticket));
        when(commentRepository.findByTicketIdOrderByCreatedAtAsc(ticket.getId()))
                .thenReturn(List.of(publicReply, internalNote));
        when(commentMapper.toResponse(publicReply)).thenReturn(responseFor(publicReply));
        when(commentMapper.toResponse(internalNote)).thenReturn(responseFor(internalNote));

        List<CommentResponse> result = service.listForTicket(agentCaller, ticket.getId());

        assertThat(result)
                .extracting(CommentResponse::body)
                .containsExactly("It is broken", "Investigating");
        verify(commentRepository, never()).findByTicketIdAndInternalFalseOrderByCreatedAtAsc(any());
    }

    @Test
    void listForTicket_customer_usesTheQueryThatExcludesInternalNotes() {
        Comment publicReply = comment(customer, "It is broken", false);
        when(ticketRepository.findOne(ArgumentMatchers.<Specification<Ticket>>any())).thenReturn(Optional.of(ticket));
        when(commentRepository.findByTicketIdAndInternalFalseOrderByCreatedAtAsc(ticket.getId()))
                .thenReturn(List.of(publicReply));
        when(commentMapper.toResponse(publicReply)).thenReturn(responseFor(publicReply));

        List<CommentResponse> result = service.listForTicket(customerCaller, ticket.getId());

        assertThat(result).extracting(CommentResponse::internal).containsOnly(false);
        verify(commentRepository, never()).findByTicketIdOrderByCreatedAtAsc(any());
    }

    @Test
    void listForTicket_ticketNotVisible_throwsNotFoundWithoutReadingComments() {
        when(ticketRepository.findOne(ArgumentMatchers.<Specification<Ticket>>any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.listForTicket(customerCaller, ticket.getId()))
                .isInstanceOf(NotFoundException.class);

        verifyNoInteractions(commentRepository, commentMapper);
    }
}