import { useCallback, useEffect, useState } from 'react'
import {
  getUnreadNotificationCount,
  listNotifications,
  markAllNotificationsRead,
  markNotificationRead,
} from '../services/notificationService.js'
import InlineAlert from './InlineAlert.jsx'

function formatTimestamp(timestamp) {
  const date = new Date(timestamp)
  if (!timestamp || Number.isNaN(date.getTime())) {
    return 'Date unavailable'
  }
  return new Intl.DateTimeFormat(undefined, {
    dateStyle: 'medium',
    timeStyle: 'short',
  }).format(date)
}

export default function NotificationCenter({ userId }) {
  const [isOpen, setIsOpen] = useState(false)
  const [notifications, setNotifications] = useState([])
  const [unreadCount, setUnreadCount] = useState(0)
  const [isLoading, setIsLoading] = useState(true)
  const [activeNotificationId, setActiveNotificationId] = useState(null)
  const [isMarkingAllRead, setIsMarkingAllRead] = useState(false)
  const [error, setError] = useState('')
  const [success, setSuccess] = useState('')

  const refresh = useCallback(async () => {
    setIsLoading(true)
    setError('')
    try {
      const [nextNotifications, unread] = await Promise.all([
        listNotifications(),
        getUnreadNotificationCount(),
      ])
      setNotifications(nextNotifications)
      setUnreadCount(unread.unreadCount)
      return true
    } catch (requestError) {
      setError(requestError.message)
      return false
    } finally {
      setIsLoading(false)
    }
  }, [])

  useEffect(() => {
    let active = true
    getUnreadNotificationCount()
      .then((unread) => {
        if (active) {
          setUnreadCount(unread.unreadCount)
        }
      })
      .catch((requestError) => {
        if (active) {
          setError(requestError.message)
        }
      })
      .finally(() => {
        if (active) {
          setIsLoading(false)
        }
      })

    return () => {
      active = false
    }
  }, [userId])

  const handleToggle = () => {
    const nextOpen = !isOpen
    setIsOpen(nextOpen)
    if (nextOpen) {
      setSuccess('')
      refresh()
    }
  }

  const handleMarkRead = async (notificationId) => {
    setActiveNotificationId(notificationId)
    setError('')
    setSuccess('')
    try {
      const updatedNotification = await markNotificationRead(notificationId)
      setNotifications((current) => current.map((notification) => (
        notification.notificationId === notificationId
          ? updatedNotification
          : notification
      )))
      const unread = await getUnreadNotificationCount()
      setUnreadCount(unread.unreadCount)
    } catch (requestError) {
      setError(requestError.message)
    } finally {
      setActiveNotificationId(null)
    }
  }

  const handleMarkAllRead = async () => {
    setIsMarkingAllRead(true)
    setError('')
    setSuccess('')
    try {
      await markAllNotificationsRead()
      if (await refresh()) {
        setSuccess('All notifications marked as read.')
      }
    } catch (requestError) {
      setError(requestError.message)
    } finally {
      setIsMarkingAllRead(false)
    }
  }

  return (
    <div className="notification-center">
      <button
        className="notification-center__toggle"
        type="button"
        aria-label={unreadCount > 0
          ? `Notifications, ${unreadCount} unread`
          : 'Notifications'}
        aria-expanded={isOpen}
        aria-controls="notification-panel"
        onClick={handleToggle}
      >
        <svg viewBox="0 0 24 24" aria-hidden="true">
          <path d="M18 9a6 6 0 0 0-12 0c0 7-3 7-3 9h18c0-2-3-2-3-9" />
          <path d="M10 21h4" />
        </svg>
        <span className="notification-center__toggle-label">Notifications</span>
        {unreadCount > 0 && (
          <span className="notification-center__badge" aria-hidden="true">
            {unreadCount > 99 ? '99+' : unreadCount}
          </span>
        )}
      </button>

      {isOpen && (
        <section
          className="notification-panel"
          id="notification-panel"
          aria-label="Notifications"
        >
          <header className="notification-panel__header">
            <div>
              <h2>Notifications</h2>
              <p>{unreadCount} unread</p>
            </div>
            <div className="notification-panel__actions">
              <button
                type="button"
                onClick={refresh}
                disabled={isLoading}
              >
                Refresh
              </button>
              <button
                type="button"
                onClick={handleMarkAllRead}
                disabled={unreadCount === 0 || isMarkingAllRead}
              >
                Mark all read
              </button>
            </div>
          </header>

          {error && <InlineAlert>{error}</InlineAlert>}
          {success && <InlineAlert tone="success">{success}</InlineAlert>}

          {isLoading ? (
            <p className="notification-panel__state" role="status">
              Loading notifications…
            </p>
          ) : notifications.length === 0 ? (
            <p className="notification-panel__state">You’re all caught up.</p>
          ) : (
            <ul className="notification-list">
              {notifications.map((notification) => (
                <li
                  className={`notification-item${notification.read ? '' : ' notification-item--unread'}`}
                  key={notification.notificationId}
                >
                  <div className="notification-item__content">
                    <div className="notification-item__title">
                      <h3>{notification.title}</h3>
                      {!notification.read && (
                        <span className="notification-item__unread-label">New</span>
                      )}
                    </div>
                    <p>{notification.message}</p>
                    <time dateTime={notification.createdAt}>
                      {formatTimestamp(notification.createdAt)}
                    </time>
                  </div>
                  {!notification.read && (
                    <button
                      className="notification-item__mark-read"
                      type="button"
                      onClick={() => handleMarkRead(notification.notificationId)}
                      disabled={activeNotificationId === notification.notificationId}
                      aria-label={`Mark ${notification.title} as read`}
                    >
                      {activeNotificationId === notification.notificationId
                        ? 'Saving…'
                        : 'Mark read'}
                    </button>
                  )}
                </li>
              ))}
            </ul>
          )}
        </section>
      )}
    </div>
  )
}
