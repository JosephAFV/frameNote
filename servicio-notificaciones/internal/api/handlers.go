package api

import (
	"context"
	"crypto/subtle"
	"encoding/json"
	"errors"
	"net/http"
	"strings"
	"time"

	"github.com/framenote/servicio-notificaciones/internal/domain"
	"github.com/framenote/servicio-notificaciones/internal/mail"
	"github.com/framenote/servicio-notificaciones/internal/store"
)

const (
	HeaderAccountID     = "X-Account-Id"
	HeaderInternalToken = "X-Internal-Token"
)

type Server struct {
	repo          store.Repository
	mailer        *mail.Mailer
	internalToken []byte
	isAtlas       bool
}

func NewServer(repo store.Repository, mailer *mail.Mailer, internalToken string, isAtlas bool) *Server {
	return &Server{
		repo:          repo,
		mailer:        mailer,
		internalToken: []byte(internalToken),
		isAtlas:       isAtlas,
	}
}

func (s *Server) Routes() http.Handler {
	mux := http.NewServeMux()

	// Salud y documentación OpenAPI para API Gateway
	mux.HandleFunc("GET /actuator/health", s.handleHealth)
	mux.HandleFunc("GET /health", s.handleHealth)
	mux.HandleFunc("GET /v3/api-docs", s.handleOpenAPI)

	// Endpoints externos (autenticados previamente en el API Gateway -> X-Account-Id)
	mux.HandleFunc("GET /api/notifications", s.handleList)
	mux.HandleFunc("GET /api/notifications/unread-count", s.handleUnreadCount)
	mux.HandleFunc("POST /api/notifications/read-all", s.handleReadAll)
	mux.HandleFunc("POST /api/notifications/{id}/read", s.handleMarkRead)

	// Endpoints internos entre microservicios (protegidos con X-Internal-Token)
	mux.HandleFunc("POST /internal/notifications", s.requireInternal(s.handleInternalNotify))
	mux.HandleFunc("POST /internal/emails", s.requireInternal(s.handleInternalEmail))

	return mux
}

func (s *Server) handleHealth(w http.ResponseWriter, r *http.Request) {
	ctx, cancel := context.WithTimeout(r.Context(), 3*time.Second)
	defer cancel()
	mode := "mongodb-local"
	if s.isAtlas {
		mode = "mongodb-atlas"
	}
	if err := s.repo.Ping(ctx); err != nil {
		writeJSON(w, http.StatusServiceUnavailable, map[string]any{
			"status":   "DOWN",
			"language": "Go",
			"database": mode,
			"error":    err.Error(),
		})
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"status":   "UP",
		"language": "Go",
		"database": mode,
	})
}

func (s *Server) handleList(w http.ResponseWriter, r *http.Request) {
	accountID, ok := requireGatewayAccount(w, r)
	if !ok {
		return
	}
	items, err := s.repo.ListByRecipient(r.Context(), accountID, 100)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "INTERNAL_ERROR", "No se pudieron consultar las notificaciones")
		return
	}
	writeJSON(w, http.StatusOK, items)
}

func (s *Server) handleUnreadCount(w http.ResponseWriter, r *http.Request) {
	accountID, ok := requireGatewayAccount(w, r)
	if !ok {
		return
	}
	count, err := s.repo.CountUnread(r.Context(), accountID)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "INTERNAL_ERROR", "No se pudo contar notificaciones")
		return
	}
	writeJSON(w, http.StatusOK, map[string]int64{"count": count})
}

func (s *Server) handleMarkRead(w http.ResponseWriter, r *http.Request) {
	accountID, ok := requireGatewayAccount(w, r)
	if !ok {
		return
	}
	id := r.PathValue("id")
	err := s.repo.MarkRead(r.Context(), id, accountID)
	if errors.Is(err, domain.ErrNotFound) {
		writeError(w, http.StatusNotFound, "NOT_FOUND", "Recurso no encontrado")
		return
	}
	if errors.Is(err, domain.ErrForbidden) {
		writeError(w, http.StatusForbidden, "FORBIDDEN", err.Error())
		return
	}
	if err != nil {
		writeError(w, http.StatusInternalServerError, "INTERNAL_ERROR", "No se pudo actualizar la notificación")
		return
	}
	writeJSON(w, http.StatusOK, map[string]bool{"ok": true})
}

func (s *Server) handleReadAll(w http.ResponseWriter, r *http.Request) {
	accountID, ok := requireGatewayAccount(w, r)
	if !ok {
		return
	}
	if err := s.repo.MarkAllRead(r.Context(), accountID); err != nil {
		writeError(w, http.StatusInternalServerError, "INTERNAL_ERROR", "No se pudieron marcar las notificaciones")
		return
	}
	writeJSON(w, http.StatusOK, map[string]bool{"ok": true})
}

func (s *Server) handleInternalNotify(w http.ResponseWriter, r *http.Request) {
	var req struct {
		RecipientIDs []string `json:"recipientIds"`
		Message      string   `json:"message"`
		Link         string   `json:"link"`
	}
	if err := json.NewDecoder(r.Body).Decode(&req); err != nil {
		writeError(w, http.StatusBadRequest, "INVALID_REQUEST", "Datos inválidos o incompletos")
		return
	}
	cleanMsg, err := domain.NormalizeMessage(req.Message)
	if errors.Is(err, domain.ErrEmptyMessage) {
		writeError(w, http.StatusBadRequest, "RULE_VIOLATION", err.Error())
		return
	}
	recipients := domain.UniqueRecipients(req.RecipientIDs)
	now := time.Now().UTC()
	docs := make([]domain.Notification, 0, len(recipients))
	for _, recipient := range recipients {
		docs = append(docs, domain.NewNotification(recipient, cleanMsg, req.Link, now))
	}
	if err := s.repo.InsertMany(r.Context(), docs); err != nil {
		writeError(w, http.StatusInternalServerError, "INTERNAL_ERROR", "Error al persistir notificaciones en MongoDB")
		return
	}
	writeJSON(w, http.StatusOK, map[string]int{"delivered": len(docs)})
}

func (s *Server) handleInternalEmail(w http.ResponseWriter, r *http.Request) {
	var req struct {
		To      string `json:"to"`
		Subject string `json:"subject"`
		Body    string `json:"body"`
	}
	if err := json.NewDecoder(r.Body).Decode(&req); err != nil || strings.TrimSpace(req.To) == "" {
		writeError(w, http.StatusBadRequest, "INVALID_REQUEST", "Destinatario inválido")
		return
	}
	s.mailer.SendAsync(req.To, req.Subject, req.Body)
	writeJSON(w, http.StatusOK, map[string]bool{"queued": true})
}

func (s *Server) requireInternal(next http.HandlerFunc) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		received := []byte(r.Header.Get(HeaderInternalToken))
		if len(received) == 0 || subtle.ConstantTimeCompare(s.internalToken, received) != 1 {
			writeError(w, http.StatusForbidden, "FORBIDDEN", "Llamada interna no autorizada")
			return
		}
		next(w, r)
	}
}

func requireGatewayAccount(w http.ResponseWriter, r *http.Request) (string, bool) {
	accountID := strings.TrimSpace(r.Header.Get(HeaderAccountID))
	if accountID == "" {
		writeError(w, http.StatusUnauthorized, "AUTHENTICATION_FAILED",
			"Acceso permitido únicamente a través del API Gateway autenticado")
		return "", false
	}
	return accountID, true
}

func (s *Server) handleOpenAPI(w http.ResponseWriter, _ *http.Request) {
	spec := map[string]any{
		"openapi": "3.0.3",
		"info": map[string]any{
			"title":       "FrameNote · Servicio Notificaciones (Go + MongoDB Atlas)",
			"version":     "2.0.0",
			"description": "Microservicio en Go con persistencia en MongoDB Atlas para notificaciones internas y despacho SMTP.",
		},
		"paths": map[string]any{
			"/api/notifications":              map[string]any{"get": map[string]any{"summary": "Listar últimas 100 notificaciones del usuario"}},
			"/api/notifications/unread-count": map[string]any{"get": map[string]any{"summary": "Contador de notificaciones no leídas"}},
			"/api/notifications/{id}/read":    map[string]any{"post": map[string]any{"summary": "Marcar una notificación como leída"}},
			"/api/notifications/read-all":     map[string]any{"post": map[string]any{"summary": "Marcar todas como leídas"}},
		},
	}
	writeJSON(w, http.StatusOK, spec)
}

func writeError(w http.ResponseWriter, status int, code, message string) {
	writeJSON(w, status, map[string]string{"error": message, "code": code})
}

func writeJSON(w http.ResponseWriter, status int, payload any) {
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	w.WriteHeader(status)
	_ = json.NewEncoder(w).Encode(payload)
}
