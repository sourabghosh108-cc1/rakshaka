package com.rakshaka.app.communication;

import com.rakshaka.app.contacts.ContactRepository;
import com.rakshaka.app.contacts.TrustedContact;
import com.rakshaka.app.core.AppExecutors;
import com.rakshaka.app.emergency.EmergencyEvent;
import com.rakshaka.app.notifications.SosMessageFormatter;
import com.rakshaka.app.storage.LocalEventStore;

import org.json.JSONObject;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Central communication orchestrator handling multi-channel SOS dispatch,
 * persistent SQLite queuing, bounded retries, deduplication, and cancellation propagation.
 */
public final class CommunicationOrchestrator implements CommunicationManager {
    private static final int MAX_ATTEMPTS = 3;

    private final LocalEventStore eventStore;
    private final ContactRepository contactRepository;
    private final AppExecutors executors;
    private final Map<ChannelType, CommunicationChannel> channels = new EnumMap<>(ChannelType.class);
    private final AtomicBoolean activeRetriesAllowed = new AtomicBoolean(false);

    public CommunicationOrchestrator(LocalEventStore eventStore,
                                     ContactRepository contactRepository,
                                     AppExecutors executors) {
        this.eventStore = eventStore;
        this.contactRepository = contactRepository;
        this.executors = executors;
    }

    @Override
    public void registerChannel(CommunicationChannel channel) {
        channels.put(channel.getChannelType(), channel);
    }

    @Override
    public void enqueueMessage(EmergencyMessage message) {
        eventStore.upsertMessage(message, 0);
    }

    @Override
    public List<EmergencyMessage> getQueuedMessages() {
        return eventStore.getRecentMessages(50);
    }

    @Override
    public int getPendingQueueCount() {
        int count = 0;
        for (EmergencyMessage msg : getQueuedMessages()) {
            if (msg.getDeliveryStatus() == DeliveryStatus.QUEUED) {
                count++;
            }
        }
        return count;
    }

    public void dispatchEmergencyNotifications(EmergencyEvent event) {
        activeRetriesAllowed.set(true);
        executors.diskIo().execute(() -> {
            String humanMessage = SosMessageFormatter.buildEmergencyMessage(event);
            List<TrustedContact> contacts = contactRepository.getContactsOrderedByPriority();
            if (contacts.isEmpty()) {
                eventStore.appendAuditLog("COMM",
                        "No trusted contacts/guardians configured; offline BLE/Wi-Fi/Mesh SOS still active.");
            }
            for (TrustedContact contact : contacts) {
                if (!activeRetriesAllowed.get()) {
                    break;
                }
                if (contact.isNotifySms()) {
                    dispatchWithRetry(event, ChannelType.SMS, contact.getPhoneNumber(), humanMessage);
                }
                if (contact.isNotifyWhatsApp()) {
                    dispatchWithRetry(event, ChannelType.WHATSAPP, contact.getPhoneNumber(), humanMessage);
                }
                if (contact.isNotifyNetwork()) {
                    String jsonPayload = buildJsonNotification(event, contact, humanMessage, "ACTIVE");
                    dispatchWithRetry(event, ChannelType.INTERNET, contact.getPhoneNumber(), jsonPayload);
                }
            }
        });
    }

    public void dispatchCancellationNotifications(EmergencyEvent cancelledEvent) {
        activeRetriesAllowed.set(false);
        executors.diskIo().execute(() -> {
            String cancelText = SosMessageFormatter.buildCancellationMessage(cancelledEvent);
            List<TrustedContact> contacts = contactRepository.getContactsOrderedByPriority();
            for (TrustedContact contact : contacts) {
                if (contact.isNotifySms()) {
                    sendOnce(cancelledEvent, ChannelType.SMS, contact.getPhoneNumber(), cancelText, "CANCEL");
                }
                if (contact.isNotifyNetwork()) {
                    String jsonPayload = buildJsonNotification(cancelledEvent, contact, cancelText, "CANCELLED");
                    sendOnce(cancelledEvent, ChannelType.INTERNET, contact.getPhoneNumber(), jsonPayload, "CANCEL");
                }
            }
        });
    }

    private void dispatchWithRetry(EmergencyEvent event, ChannelType type, String recipient, String payload) {
        String dedupMsgId = event.getEventId() + ":" + type.name() + ":" + recipient + ":seq" + event.getSequenceNumber();
        long now = System.currentTimeMillis();
        EmergencyMessage msg = new EmergencyMessage(
                dedupMsgId, event.getEventId(), event.getOriginDeviceId(),
                recipient, type, payload, DeliveryStatus.QUEUED, now, event.getExpiresAtMs()
        );
        eventStore.upsertMessage(msg, 0);

        CommunicationChannel channel = channels.get(type);
        if (channel == null) {
            eventStore.updateMessageStatus(dedupMsgId, DeliveryStatus.FAILED, 1);
            return;
        }

        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            if (!activeRetriesAllowed.get()) {
                return;
            }
            DeliveryStatus status = channel.send(msg);
            eventStore.updateMessageStatus(dedupMsgId, status, attempt);
            if (status != DeliveryStatus.FAILED && status != DeliveryStatus.QUEUED) {
                return;
            }
            if (type == ChannelType.WHATSAPP) {
                return;
            }
            try {
                Thread.sleep(2500L * attempt);
            } catch (InterruptedException ignored) {
                return;
            }
        }
    }

    private void sendOnce(EmergencyEvent event, ChannelType type, String recipient, String payload, String tag) {
        String msgId = event.getEventId() + ":" + tag + ":" + type.name() + ":" + recipient;
        long now = System.currentTimeMillis();
        EmergencyMessage msg = new EmergencyMessage(
                msgId, event.getEventId(), event.getOriginDeviceId(),
                recipient, type, payload, DeliveryStatus.QUEUED, now, now + 600_000L
        );
        eventStore.upsertMessage(msg, 1);
        CommunicationChannel channel = channels.get(type);
        if (channel != null) {
            DeliveryStatus status = channel.send(msg);
            eventStore.updateMessageStatus(msgId, status, 1);
        }
    }

    private String buildJsonNotification(EmergencyEvent event, TrustedContact contact, String text, String status) {
        JSONObject obj = new JSONObject();
        try {
            obj.put("session_id", event.getEventId());
            obj.put("status", status);
            obj.put("mode", event.getOperationMode().name());
            obj.put("recipient_name", contact.getName());
            obj.put("recipient_role", contact.getRole().name());
            obj.put("latitude", event.getLocationSnapshot().getLatitude());
            obj.put("longitude", event.getLocationSnapshot().getLongitude());
            obj.put("accuracy_m", event.getLocationSnapshot().getAccuracyMeters());
            obj.put("message", text);
        } catch (Exception ignored) {
        }
        return obj.toString();
    }
}
