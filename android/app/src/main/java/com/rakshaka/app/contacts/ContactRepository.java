package com.rakshaka.app.contacts;

import java.util.List;

/**
 * Repository contract for protected trusted-contact storage (Milestone 4).
 */
public interface ContactRepository {
    List<TrustedContact> getContactsOrderedByPriority();
    int getContactCount();
    void upsertContact(TrustedContact contact);
    void deleteContact(String contactId);
}
