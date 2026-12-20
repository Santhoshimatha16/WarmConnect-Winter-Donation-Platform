package com.warmconnect.repository;

import com.warmconnect.model.Notification;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Repository
@Profile("local")
public class InMemoryNotificationRepository implements NotificationRepository {

    private static final String RECORD_TYPE = "notification";
    private final ConcurrentHashMap<String, Notification> notifications =
            new ConcurrentHashMap<>();
    private final LocalPersistenceStore persistenceStore;

    public InMemoryNotificationRepository() {
        this(null);
    }

    @Autowired
    public InMemoryNotificationRepository(LocalPersistenceStore persistenceStore) {
        this.persistenceStore = persistenceStore;
        if (persistenceStore != null) {
            persistenceStore.loadAll(RECORD_TYPE, Notification.class)
                    .forEach(notification -> notifications.put(
                            key(notification.getRecipientId(),
                                    notification.getNotificationId()),
                            notification));
        }
    }

    @Override
    public boolean createIfAbsent(Notification notification) {
        boolean created = notifications.putIfAbsent(key(
                notification.getRecipientId(),
                notification.getNotificationId()), copy(notification)) == null;
        if (created) {
            persist(notification);
        }
        return created;
    }

    @Override
    public List<Notification> findByRecipientId(String recipientId) {
        return notifications.values().stream()
                .filter(notification -> recipientId.equals(notification.getRecipientId()))
                .sorted(Comparator.comparing(Notification::getCreatedAt).reversed())
                .map(InMemoryNotificationRepository::copy)
                .toList();
    }

    @Override
    public Optional<Notification> findByRecipientIdAndNotificationId(
            String recipientId,
            String notificationId) {
        return Optional.ofNullable(notifications.get(key(recipientId, notificationId)))
                .map(InMemoryNotificationRepository::copy);
    }

    @Override
    public Optional<Notification> markRead(
            String recipientId,
            String notificationId,
            Instant readAt) {
        String key = key(recipientId, notificationId);
        Notification[] marked = new Notification[1];
        notifications.computeIfPresent(key, (ignored, current) -> {
            if (current.getReadAt() == null) {
                current.setReadAt(readAt);
                marked[0] = copy(current);
            }
            return current;
        });
        if (marked[0] != null) {
            persist(marked[0]);
        }
        return Optional.ofNullable(marked[0]);
    }

    @Override
    public int countUnread(String recipientId) {
        return (int) notifications.values().stream()
                .filter(notification -> recipientId.equals(notification.getRecipientId()))
                .filter(notification -> notification.getReadAt() == null)
                .count();
    }

    private static String key(String recipientId, String notificationId) {
        return recipientId + "\u0000" + notificationId;
    }

    private static Notification copy(Notification source) {
        Notification copy = new Notification();
        copy.setNotificationId(source.getNotificationId());
        copy.setRecipientId(source.getRecipientId());
        copy.setType(source.getType());
        copy.setTitle(source.getTitle());
        copy.setMessage(source.getMessage());
        copy.setReferenceType(source.getReferenceType());
        copy.setReferenceId(source.getReferenceId());
        copy.setCreatedAt(source.getCreatedAt());
        copy.setReadAt(source.getReadAt());
        return copy;
    }

    private void persist(Notification notification) {
        if (persistenceStore != null) {
            persistenceStore.save(
                    RECORD_TYPE,
                    notification.getRecipientId() + ":"
                            + notification.getNotificationId(),
                    notification);
        }
    }
}
