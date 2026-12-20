package main

import (
	"context"
	"log"
	"net/http"
	"os"
	"os/signal"
	"strings"
	"syscall"
	"time"

	"github.com/framenote/servicio-notificaciones/internal/api"
	"github.com/framenote/servicio-notificaciones/internal/mail"
	"github.com/framenote/servicio-notificaciones/internal/store"
	"go.mongodb.org/mongo-driver/mongo"
	"go.mongodb.org/mongo-driver/mongo/options"
)

func main() {
	port := envOrDefault("PORT", "8086")
	mongoURI := envOrDefault("MONGODB_URI", "mongodb://mongo:27017")
	mongoDB := envOrDefault("MONGODB_DB_NOTIFICACIONES", "framenote_notificaciones")
	internalToken := envOrDefault("INTERNAL_TOKEN", "dev-only-internal-token-0123456789")

	if len(internalToken) < 24 {
		log.Fatalf("INTERNAL_TOKEN debe tener al menos 24 caracteres")
	}

	isAtlas := strings.HasPrefix(mongoURI, "mongodb+srv://") || strings.Contains(mongoURI, "mongodb.net")
	ctx, cancel := context.WithTimeout(context.Background(), 20*time.Second)
	defer cancel()

	clientOpts := options.Client().
		ApplyURI(mongoURI).
		SetServerSelectionTimeout(15 * time.Second).
		SetAppName("framenote-servicio-notificaciones-go")

	client, err := mongo.Connect(ctx, clientOpts)
	if err != nil {
		log.Fatalf("Error al inicializar cliente MongoDB: %v", err)
	}
	if err := client.Ping(ctx, nil); err != nil {
		log.Fatalf("No se pudo conectar a MongoDB (%s): %v", maskURI(mongoURI), err)
	}

	repo, err := store.NewMongoRepository(ctx, client, mongoDB)
	if err != nil {
		log.Fatalf("No se pudieron crear índices en MongoDB: %v", err)
	}

	mailer := mail.NewMailer(
		os.Getenv("SMTP_HOST"),
		os.Getenv("SMTP_PORT"),
		os.Getenv("SMTP_USERNAME"),
		os.Getenv("SMTP_PASSWORD"),
		os.Getenv("MAIL_FROM"),
	)

	srv := api.NewServer(repo, mailer, internalToken, isAtlas)
	httpServer := &http.Server{
		Addr:              ":" + port,
		Handler:           srv.Routes(),
		ReadHeaderTimeout: 5 * time.Second,
		ReadTimeout:       15 * time.Second,
		WriteTimeout:      15 * time.Second,
	}

	go func() {
		log.Printf("servicio-notificaciones (Go 1.23) escuchando en :%s · MongoDB=%s (Atlas=%v)", port, mongoDB, isAtlas)
		if err := httpServer.ListenAndServe(); err != nil && err != http.ErrServerClosed {
			log.Fatalf("Fallo en servidor HTTP: %v", err)
		}
	}()

	stop := make(chan os.Signal, 1)
	signal.Notify(stop, syscall.SIGINT, syscall.SIGTERM)
	<-stop

	shutdownCtx, shutdownCancel := context.WithTimeout(context.Background(), 10*time.Second)
	defer shutdownCancel()
	_ = httpServer.Shutdown(shutdownCtx)
	_ = client.Disconnect(shutdownCtx)
}

func envOrDefault(key, fallback string) string {
	v := strings.TrimSpace(os.Getenv(key))
	if v == "" {
		return fallback
	}
	return v
}

func maskURI(uri string) string {
	if idx := strings.Index(uri, "@"); idx > 0 {
		schemeEnd := strings.Index(uri, "://")
		if schemeEnd > 0 {
			return uri[:schemeEnd+3] + "***@" + uri[idx+1:]
		}
	}
	return uri
}
