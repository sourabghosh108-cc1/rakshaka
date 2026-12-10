package com.rakshaka.app.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.rakshaka.app.R;
import com.rakshaka.app.communication.DeliveryStatus;
import com.rakshaka.app.communication.EmergencyMessage;
import com.rakshaka.app.contacts.TrustedContact;
import com.rakshaka.app.core.RakshakaApp;
import com.rakshaka.app.core.ServiceContainer;
import com.rakshaka.app.databinding.FragmentContactsBinding;

import java.util.List;
import java.util.UUID;

/**
 * Trusted Contacts and Guardians configuration + real message delivery queue view.
 */
public final class ContactsFragment extends Fragment {
    private FragmentContactsBinding binding;
    private ServiceContainer services;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentContactsBinding.inflate(inflater, container, false);
        services = ((RakshakaApp) requireActivity().getApplication()).getServices();

        binding.btnAddContact.setOnClickListener(v -> saveNewContact());
        refreshLists();
        return binding.getRoot();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (binding != null) {
            refreshLists();
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }

    private void saveNewContact() {
        String name = binding.etContactName.getText().toString().trim();
        String phone = binding.etContactPhone.getText().toString().trim();
        if (name.isEmpty() || phone.length() < 6) {
            Toast.makeText(requireContext(), "Enter a valid name and phone number.", Toast.LENGTH_SHORT).show();
            return;
        }
        TrustedContact.Role role = binding.rbRoleGuardian.isChecked()
                ? TrustedContact.Role.GUARDIAN
                : TrustedContact.Role.TRUSTED_CONTACT;
        int priority = (role == TrustedContact.Role.GUARDIAN) ? 1 : 2;
        TrustedContact contact = new TrustedContact(
                "CNT-" + UUID.randomUUID().toString().substring(0, 8),
                name,
                phone,
                role,
                priority,
                binding.cbNotifySms.isChecked(),
                binding.cbNotifyWhatsapp.isChecked(),
                binding.cbNotifyNetwork.isChecked()
        );
        services.getContactRepository().upsertContact(contact);
        services.getLocalEventStore().appendAuditLog("CONTACTS",
                "Saved " + role.getLabel() + ": " + name);
        binding.etContactName.setText("");
        binding.etContactPhone.setText("");
        refreshLists();
    }

    private void refreshLists() {
        binding.layoutContactsList.removeAllViews();
        binding.layoutMessageQueue.removeAllViews();

        List<TrustedContact> contacts = services.getContactRepository().getContactsOrderedByPriority();
        if (contacts.isEmpty()) {
            UiHelpers.addStatusCard(requireContext(), binding.layoutContactsList,
                    "No Contacts Configured",
                    "Empty",
                    R.color.status_warn,
                    "Add at least one Guardian or Trusted Contact above so SMS/WhatsApp/Network SOS alerts can reach them.");
        } else {
            for (TrustedContact c : contacts) {
                String details = c.getRole().getLabel() + " (Priority " + c.getPriority() + ")\n"
                        + "Phone: " + c.getPhoneNumber() + "\n"
                        + "Channels: "
                        + (c.isNotifySms() ? "[SMS] " : "")
                        + (c.isNotifyWhatsApp() ? "[WhatsApp] " : "")
                        + (c.isNotifyNetwork() ? "[Network]" : "");
                LinearLayout card = UiHelpers.addStatusCard(requireContext(), binding.layoutContactsList,
                        c.getName(), c.getRole().getLabel(), R.color.accent_blue, details);
                Button removeBtn = new Button(requireContext());
                removeBtn.setText("Remove");
                removeBtn.setOnClickListener(v -> {
                    services.getContactRepository().deleteContact(c.getContactId());
                    refreshLists();
                });
                card.addView(removeBtn);
            }
        }

        List<EmergencyMessage> queue = services.getCommunicationManager().getQueuedMessages();
        if (queue.isEmpty()) {
            UiHelpers.addStatusCard(requireContext(), binding.layoutMessageQueue,
                    "No Emergency Messages Dispatched Yet",
                    "Idle",
                    R.color.status_neutral,
                    "Messages queued during an active emergency will show real SENT / DELIVERED / FAILED states here.");
        } else {
            for (EmergencyMessage msg : queue) {
                int color = msg.getDeliveryStatus() == DeliveryStatus.DELIVERED ? R.color.status_ok
                        : (msg.getDeliveryStatus() == DeliveryStatus.FAILED ? R.color.status_error : R.color.status_warn);
                UiHelpers.addStatusCard(requireContext(), binding.layoutMessageQueue,
                        msg.getPreferredChannel().name() + " -> " + msg.getRecipientId(),
                        msg.getDeliveryStatus().getLabel(),
                        color,
                        "Session: " + msg.getEventId()
                                + " · Created: " + UiHelpers.formatTimestamp(msg.getCreatedAtMs())
                );
            }
        }
    }
}
