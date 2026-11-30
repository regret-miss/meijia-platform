-- Persist file integrity metadata generated before a style asset becomes active.
ALTER TABLE `nail_style_asset`
  ADD COLUMN `sha256` char(64) NOT NULL DEFAULT '' AFTER `thumbnail_object_key`,
  ADD KEY `idx_nail_style_sha256` (`tenant_id`, `sha256`);
