ALTER TABLE nail_consumer_browse_history
  ADD COLUMN view_count INT NOT NULL DEFAULT 1 AFTER shape_label;
