package domain

import (
	"errors"
	"regexp"
	"strings"
	"time"

	"github.com/google/uuid"
)

var (
	ErrEmptyMessage = errors.New("Mensaje vacío")
	ErrNotFound     = errors.New("Notificación no encontrada")
	ErrForbidden    = errors.New("No es tu notificación")
	safeLinkRegex   = regexp.MustCompile(`^/[A-Za-z0-9/_-]{1,250}$`)
)

// Notification representa un aviso interno persistido en MongoDB (Atlas o instancia dedicada).
type Notification struct {
	ID          string    `bson:"_id" json:"id"`
	RecipientID string    `bson:"recipientId" json:"-"`
	Message     string    `bson:"message" json:"message"`
	Link        *string   `bson:"link,omitempty" json:"link"`
	Read        bool      `bson:"read" json:"read"`
	CreatedAt   time.Time `bson:"createdAt" json:"createdAt"`
}

// SafeLink acepta únicamente rutas internas seguras ("/projects/...") y descarta URLs externas o javascript:.
func SafeLink(raw string) *string {
	trimmed := strings.TrimSpace(raw)
	if trimmed == "" || !safeLinkRegex.MatchString(trimmed) {
		return nil
	}
	return &trimmed
}

// NormalizeMessage valida y recorta mensajes largos a un máximo de 1000 caracteres.
func NormalizeMessage(raw string) (string, error) {
	if strings.TrimSpace(raw) == "" {
		return "", ErrEmptyMessage
	}
	runes := []rune(raw)
	if len(runes) > 1000 {
		return string(runes[:999]) + "…", nil
	}
	return raw, nil
}

// UniqueRecipients filtra IDs vacíos y elimina duplicados conservando el orden.
func UniqueRecipients(ids []string) []string {
	seen := make(map[string]struct{}, len(ids))
	result := make([]string, 0, len(ids))
	for _, raw := range ids {
		clean := strings.TrimSpace(raw)
		if clean == "" {
			continue
		}
		if _, exists := seen[clean]; !exists {
			seen[clean] = struct{}{}
			result = append(result, clean)
		}
	}
	return result
}

func NewNotification(recipientID, message, rawLink string, now time.Time) Notification {
	return Notification{
		ID:          uuid.NewString(),
		RecipientID: recipientID,
		Message:     message,
		Link:        SafeLink(rawLink),
		Read:        false,
		CreatedAt:   now.UTC(),
	}
}
