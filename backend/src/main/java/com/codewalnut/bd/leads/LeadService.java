package com.codewalnut.bd.leads;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.codewalnut.bd.accounts.AccountKey;
import com.codewalnut.bd.accounts.AccountRegistry;
import com.codewalnut.bd.contacts.ContactRegistry;
import com.codewalnut.bd.contacts.ContactService;
import com.codewalnut.bd.engagement.Conversations;
import com.codewalnut.bd.opportunities.OpportunityService;
import com.codewalnut.bd.reporting.OpportunityQueries;
import com.codewalnut.bd.shared.AuditLog;
import com.codewalnut.bd.shared.CurrentUser;
import com.codewalnut.bd.shared.NotFoundException;
import com.codewalnut.bd.shared.Role;
import com.codewalnut.bd.shared.RuleViolationException;

/**
 * New lead (ADR-0027): from a lead to an account, contact, opportunity and conversation in one step, reusing what we
 * already have. The person chooses what to attach to; nothing is merged automatically.
 */
@Service
public class LeadService {

    static final Set<String> CHANNELS = Set.of("EMAIL", "LINKEDIN_MESSAGE", "CALL", "MEETING", "EVENT", "REFERRAL");

    public record Match(List<AccountMatch> accounts) {}

    public record AccountMatch(long id, String name, String parentCompany, String city, String websiteDomain,
                               List<OpportunityRef> openOpportunities, List<ContactRegistry.Person> contacts) {}

    public record OpportunityRef(long id, String name, String stageLabel, String ownerName) {}

    /** A new account, when the lead's company is not in BeeDi yet. */
    public record NewAccount(String name, String parentCompany, String city, String websiteDomain, String industry) {}

    /** A new contact, when the person is not in BeeDi yet. */
    public record NewContact(String fullName, String title, String persona, String email, String linkedinUrl, String phone) {}

    /**
     * Give {@code accountId} or {@code newAccount}; {@code contactId} or {@code newContact}; and {@code opportunityId} to
     * attach to an open opportunity, or {@code opportunityName} (and type and need) for a new one.
     */
    public record NewLead(Long accountId, NewAccount newAccount, Long contactId, NewContact newContact, Long opportunityId,
                          String opportunityName, String opportunityType, String need, String source, String sourceDetail,
                          String channel, String message) {}

    public record Created(long accountId, boolean accountCreated, long contactId, boolean contactCreated, long opportunityId,
                          boolean opportunityCreated, long conversationId) {}

    private final AccountRegistry accounts;
    private final ContactRegistry contactRegistry;
    private final ContactService contacts;
    private final OpportunityService opportunities;
    private final OpportunityQueries opportunityQueries;
    private final Conversations conversations;
    private final AuditLog audit;

    LeadService(AccountRegistry accounts, ContactRegistry contactRegistry, ContactService contacts, OpportunityService opportunities,
                OpportunityQueries opportunityQueries, Conversations conversations, AuditLog audit) {
        this.accounts = accounts;
        this.contactRegistry = contactRegistry;
        this.contacts = contacts;
        this.opportunities = opportunities;
        this.opportunityQueries = opportunityQueries;
        this.conversations = conversations;
        this.audit = audit;
    }

    /** Accounts that match the company or domain, with their open opportunities and people (the person's name first). */
    public Match match(String company, String domain, String person) {
        List<AccountRegistry.Found> found = new ArrayList<>(accounts.search(blank(company) ? null : company.strip(), 6));
        String d = blank(domain) ? null : AccountKey.normaliseDomain(domain);
        if (d != null) {
            for (AccountRegistry.Found f : accounts.search(d, 6)) {
                if (found.stream().noneMatch(x -> x.id() == f.id())) {
                    found.add(f);
                }
            }
        }
        List<AccountMatch> out = new ArrayList<>();
        for (AccountRegistry.Found f : found.subList(0, Math.min(found.size(), 8))) {
            List<OpportunityRef> open = opportunityQueries.openAt(f.id()).stream()
                .map(o -> new OpportunityRef(o.id(), o.name(), o.stageLabel(), o.ownerName())).toList();
            out.add(new AccountMatch(f.id(), f.name(), f.parentCompany(), f.city(), f.websiteDomain(), open,
                contactRegistry.atAccounts(List.of(f.id()), person, 8)));
        }
        return new Match(out);
    }

    @Transactional
    public Created create(NewLead in, CurrentUser user) {
        user.require(Role.PIPELINE_EDITORS);
        List<String> problems = new ArrayList<>();
        if (in == null) {
            throw new RuleViolationException(List.of("Fill in the lead."));
        }
        String source = in.source() == null ? null : in.source().strip().toUpperCase(Locale.ROOT);
        if (source == null || !OpportunityService.LEAD_SOURCES.contains(source)) {
            problems.add("Say where the lead came from.");
        }
        String channel = in.channel() == null || in.channel().isBlank() ? "EMAIL" : in.channel().strip().toUpperCase(Locale.ROOT);
        if (!CHANNELS.contains(channel)) {
            problems.add("Choose how the lead reached us: email, LinkedIn, call, meeting, event or referral.");
        }
        String message = blank(in.message()) ? null : in.message().strip();
        if (message == null) {
            problems.add("Paste or describe the lead: what did they ask for?");
        } else if (message.length() > 2000) {
            problems.add("Keep the lead's message under 2,000 characters: the key part is enough.");
        }
        if (in.accountId() == null && in.newAccount() == null) {
            problems.add("Choose the company, or add it as a new account.");
        }
        if (in.contactId() == null && in.newContact() == null) {
            problems.add("Choose the person, or add them as a new contact.");
        }
        if (in.opportunityId() == null && blank(in.opportunityName())) {
            problems.add("Attach the lead to an open opportunity, or name a new one.");
        }
        NewAccount na = in.newAccount();
        if (in.accountId() == null && na != null) {
            if (blank(na.name())) problems.add("Give the company's name.");
            if (blank(na.city())) problems.add("Give the company's city (the centre the lead is for).");
            if (blank(na.websiteDomain()) || !AccountKey.isValidDomain(AccountKey.normaliseDomain(na.websiteDomain()))) {
                problems.add("Give the company's website domain, for example example-gcc.test.");
            }
        }
        if (!problems.isEmpty()) {
            throw new RuleViolationException(problems);
        }

        // 1. The account: the chosen one, the one with the same domain and city, or a new one.
        long accountId;
        boolean accountCreated = false;
        if (in.accountId() != null) {
            if (!accounts.exists(in.accountId())) {
                throw new NotFoundException("Account", in.accountId());
            }
            accountId = in.accountId();
        } else {
            var existing = accounts.findByKey(na.websiteDomain(), na.city());
            if (existing.isPresent()) {
                accountId = existing.get();
            } else {
                String parent = blank(na.parentCompany()) ? na.name().strip() : na.parentCompany().strip();
                accountId = accounts.upsert(new AccountRegistry.AccountData(na.name().strip(), parent, null, na.city().strip(),
                    na.websiteDomain(), blank(na.industry()) ? null : na.industry().strip(), null, null, List.of(), "PROSPECT",
                    user.id(), "New lead", null)).id();
                accountCreated = true;
                audit.record("account", accountId, AuditLog.Action.CREATE, Map.of("source", "New lead"), user.id());
            }
        }

        // 2. The contact: the chosen one, one with the same name at the account, or a new one.
        long contactId;
        boolean contactCreated = false;
        if (in.contactId() != null) {
            long at = contactRegistry.accountOf(in.contactId()).orElseThrow(() -> new NotFoundException("Contact", in.contactId()));
            if (at != accountId) {
                throw new RuleViolationException(List.of("That person is at another account. Choose someone at this account."));
            }
            contactId = in.contactId();
        } else {
            NewContact nc = in.newContact();
            var same = contactRegistry.findByName(accountId, nc.fullName());
            if (same.isPresent()) {
                contactId = same.get();
            } else {
                contactId = contacts.create(new ContactService.Input(accountId, nc.fullName(), nc.title(),
                    blank(nc.persona()) ? "OTHER" : nc.persona(), nc.linkedinUrl(), nc.email(), nc.phone(), null, "New lead",
                    "BUSINESS_CONTACT", null), user);
                contactCreated = true;
            }
        }

        // 3. The opportunity: the chosen open one at this account, or a new one at the first stage.
        long opportunityId;
        boolean opportunityCreated = false;
        if (in.opportunityId() != null) {
            OpportunityQueries.Opportunity o = opportunityQueries.get(in.opportunityId());
            if (o.accountId() != accountId) {
                throw new RuleViolationException(List.of("That opportunity is at another account."));
            }
            if (!"OPEN".equals(o.stageOutcome())) {
                throw new RuleViolationException(List.of("That opportunity is closed. Start a new one for this lead."));
            }
            opportunityId = o.id();
            if (o.leadSource() == null) {
                opportunities.setLeadSource(opportunityId, source, in.sourceDetail(), user);
            }
        } else {
            String type = blank(in.opportunityType()) ? "STAFF_AUGMENTATION" : in.opportunityType().strip().toUpperCase(Locale.ROOT);
            opportunityId = opportunities.create(new OpportunityService.Input(accountId, in.opportunityName().strip(), type, user.id(),
                null, null, null, contactId, blank(in.need()) ? null : in.need().strip(), null, List.of(), null, null, null, null,
                null, null), user);
            opportunities.setLeadSource(opportunityId, source, in.sourceDetail(), user);
            opportunityCreated = true;
        }

        // 4. The conversation: the lead's message as the first touch, linked to the opportunity, reply due tomorrow.
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        String topic = opportunityQueries.get(opportunityId).name();
        long conversationId = conversations.startFromLead(accountId, contactId, topic, channel, "New lead: " + message, today,
            today.plusDays(1), user);
        conversations.linkOpportunity(conversationId, opportunityId, user);
        audit.record("lead", opportunityId, AuditLog.Action.CREATE, Map.of("source", source, "account", accountId,
            "opportunityCreated", opportunityCreated), user.id());
        return new Created(accountId, accountCreated, contactId, contactCreated, opportunityId, opportunityCreated, conversationId);
    }

    /** Sets where an existing opportunity's lead came from (pipeline roles). */
    public void source(long opportunityId, String source, String detail, CurrentUser user) {
        user.require(Role.PIPELINE_EDITORS);
        opportunities.setLeadSource(opportunityId, source == null ? null : source.strip().toUpperCase(Locale.ROOT), detail, user);
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
