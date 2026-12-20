package store

import (
	"context"
	"time"

	"github.com/framenote/servicio-notificaciones/internal/domain"
	"go.mongodb.org/mongo-driver/bson"
	"go.mongodb.org/mongo-driver/mongo"
	"go.mongodb.org/mongo-driver/mongo/options"
)

type Repository interface {
	InsertMany(ctx context.Context, items []domain.Notification) error
	ListByRecipient(ctx context.Context, recipientID string, limit int64) ([]domain.Notification, error)
	CountUnread(ctx context.Context, recipientID string) (int64, error)
	MarkRead(ctx context.Context, id string, recipientID string) error
	MarkAllRead(ctx context.Context, recipientID string) error
	Ping(ctx context.Context) error
}

type MongoRepository struct {
	collection *mongo.Collection
	client     *mongo.Client
}

func NewMongoRepository(ctx context.Context, client *mongo.Client, dbName string) (*MongoRepository, error) {
	col := client.Database(dbName).Collection("notifications")
	_, err := col.Indexes().CreateMany(ctx, []mongo.IndexModel{
		{
			Keys: bson.D{{Key: "recipientId", Value: 1}, {Key: "createdAt", Value: -1}},
		},
		{
			Keys: bson.D{{Key: "recipientId", Value: 1}, {Key: "read", Value: 1}},
		},
	})
	if err != nil {
		return nil, err
	}
	return &MongoRepository{collection: col, client: client}, nil
}

func (r *MongoRepository) InsertMany(ctx context.Context, items []domain.Notification) error {
	if len(items) == 0 {
		return nil
	}
	docs := make([]interface{}, 0, len(items))
	for _, item := range items {
		docs = append(docs, item)
	}
	_, err := r.collection.InsertMany(ctx, docs)
	return err
}

func (r *MongoRepository) ListByRecipient(ctx context.Context, recipientID string, limit int64) ([]domain.Notification, error) {
	opts := options.Find().SetSort(bson.D{{Key: "createdAt", Value: -1}}).SetLimit(limit)
	cursor, err := r.collection.Find(ctx, bson.M{"recipientId": recipientID}, opts)
	if err != nil {
		return nil, err
	}
	defer cursor.Close(ctx)

	result := make([]domain.Notification, 0)
	for cursor.Next(ctx) {
		var n domain.Notification
		if err := cursor.Decode(&n); err != nil {
			return nil, err
		}
		result = append(result, n)
	}
	return result, cursor.Err()
}

func (r *MongoRepository) CountUnread(ctx context.Context, recipientID string) (int64, error) {
	return r.collection.CountDocuments(ctx, bson.M{"recipientId": recipientID, "read": false})
}

func (r *MongoRepository) MarkRead(ctx context.Context, id string, recipientID string) error {
	var existing domain.Notification
	err := r.collection.FindOne(ctx, bson.M{"_id": id}).Decode(&existing)
	if err == mongo.ErrNoDocuments {
		return domain.ErrNotFound
	}
	if err != nil {
		return err
	}
	if existing.RecipientID != recipientID {
		return domain.ErrForbidden
	}
	_, err = r.collection.UpdateOne(ctx, bson.M{"_id": id}, bson.M{"$set": bson.M{"read": true, "readAt": time.Now().UTC()}})
	return err
}

func (r *MongoRepository) MarkAllRead(ctx context.Context, recipientID string) error {
	_, err := r.collection.UpdateMany(
		ctx,
		bson.M{"recipientId": recipientID, "read": false},
		bson.M{"$set": bson.M{"read": true, "readAt": time.Now().UTC()}},
	)
	return err
}

func (r *MongoRepository) Ping(ctx context.Context) error {
	return r.client.Ping(ctx, nil)
}
