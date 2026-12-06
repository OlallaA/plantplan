-- PlantPlan schema for MySQL 8.4. The bundled public catalog is loaded at startup.

CREATE TABLE `users` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `credential_version` bigint DEFAULT NULL,
  `email` varchar(255) NOT NULL,
  `name` varchar(255) NOT NULL,
  `password` varchar(255) NOT NULL,
  `email_change_digest` varchar(64) DEFAULT NULL,
  `pending_email` varchar(150) DEFAULT NULL,
  `email_change_expires_at` datetime(6) DEFAULT NULL,
  `role` enum('ADMIN','USER') NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `UK6dotkott2kjsp8vw4d0m25fb7` (`email`),
  UNIQUE KEY `UKfgco1juscii5psjro97srg2j0` (`email_change_digest`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `catalog_crops` (
  `id` varchar(40) NOT NULL,
  `growing_source` varchar(500) DEFAULT NULL,
  `harvest_end` enum('APRIL','AUGUST','DECEMBER','FEBRUARY','JANUARY','JULY','JUNE','MARCH','MAY','NOVEMBER','OCTOBER','SEPTEMBER') DEFAULT NULL,
  `harvest_start` enum('APRIL','AUGUST','DECEMBER','FEBRUARY','JANUARY','JULY','JUNE','MARCH','MAY','NOVEMBER','OCTOBER','SEPTEMBER') DEFAULT NULL,
  `name_es` varchar(255) DEFAULT NULL,
  `name_gl` varchar(255) DEFAULT NULL,
  `notes_es` text,
  `notes_gl` text,
  `planting_method` enum('CLOVE','DIRECT','PROTECTED','SEEDBED','TUBER') DEFAULT NULL,
  `sowing_end` enum('APRIL','AUGUST','DECEMBER','FEBRUARY','JANUARY','JULY','JUNE','MARCH','MAY','NOVEMBER','OCTOBER','SEPTEMBER') DEFAULT NULL,
  `sowing_start` enum('APRIL','AUGUST','DECEMBER','FEBRUARY','JANUARY','JULY','JUNE','MARCH','MAY','NOVEMBER','OCTOBER','SEPTEMBER') DEFAULT NULL,
  `sun_exposure` enum('FULL_SUN','PARTIAL_SHADE','PARTIAL_SUN','SHADE') DEFAULT NULL,
  `transplant_end` enum('APRIL','AUGUST','DECEMBER','FEBRUARY','JANUARY','JULY','JUNE','MARCH','MAY','NOVEMBER','OCTOBER','SEPTEMBER') DEFAULT NULL,
  `transplant_start` enum('APRIL','AUGUST','DECEMBER','FEBRUARY','JANUARY','JULY','JUNE','MARCH','MAY','NOVEMBER','OCTOBER','SEPTEMBER') DEFAULT NULL,
  `water_max` int NOT NULL,
  `water_min` int NOT NULL,
  `watering_general` bit(1) NOT NULL,
  `watering_source` varchar(500) DEFAULT NULL,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `gardens` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `latitude` double DEFAULT NULL,
  `location` varchar(255) DEFAULT NULL,
  `longitude` double DEFAULT NULL,
  `name` varchar(255) NOT NULL,
  `user_id` bigint NOT NULL,
  PRIMARY KEY (`id`),
  KEY `FKf5ejdmdy30on4c9i4an99phgc` (`user_id`),
  CONSTRAINT `FKf5ejdmdy30on4c9i4an99phgc` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `crop_sheets` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `harvest_end_month` enum('APRIL','AUGUST','DECEMBER','FEBRUARY','JANUARY','JULY','JUNE','MARCH','MAY','NOVEMBER','OCTOBER','SEPTEMBER') DEFAULT NULL,
  `harvest_start_month` enum('APRIL','AUGUST','DECEMBER','FEBRUARY','JANUARY','JULY','JUNE','MARCH','MAY','NOVEMBER','OCTOBER','SEPTEMBER') DEFAULT NULL,
  `name` varchar(255) NOT NULL,
  `notes` text,
  `sowing_end_month` enum('APRIL','AUGUST','DECEMBER','FEBRUARY','JANUARY','JULY','JUNE','MARCH','MAY','NOVEMBER','OCTOBER','SEPTEMBER') DEFAULT NULL,
  `sowing_start_month` enum('APRIL','AUGUST','DECEMBER','FEBRUARY','JANUARY','JULY','JUNE','MARCH','MAY','NOVEMBER','OCTOBER','SEPTEMBER') DEFAULT NULL,
  `sun_exposure` enum('FULL_SUN','PARTIAL_SHADE','PARTIAL_SUN','SHADE') DEFAULT NULL,
  `transplant_end_month` enum('APRIL','AUGUST','DECEMBER','FEBRUARY','JANUARY','JULY','JUNE','MARCH','MAY','NOVEMBER','OCTOBER','SEPTEMBER') DEFAULT NULL,
  `transplant_start_month` enum('APRIL','AUGUST','DECEMBER','FEBRUARY','JANUARY','JULY','JUNE','MARCH','MAY','NOVEMBER','OCTOBER','SEPTEMBER') DEFAULT NULL,
  `variety` varchar(255) DEFAULT NULL,
  `watering_frequency_days` int DEFAULT NULL,
  `catalog_crop_id` varchar(40) DEFAULT NULL,
  `user_id` bigint NOT NULL,
  PRIMARY KEY (`id`),
  KEY `FK6na9wdxd3kekgsjh1e6qxb3ed` (`catalog_crop_id`),
  KEY `FKsxqxgb9cybcliv4hjxor4pk97` (`user_id`),
  CONSTRAINT `FK6na9wdxd3kekgsjh1e6qxb3ed` FOREIGN KEY (`catalog_crop_id`) REFERENCES `catalog_crops` (`id`),
  CONSTRAINT `FKsxqxgb9cybcliv4hjxor4pk97` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `seeds` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `notes` text,
  `quantity` int NOT NULL,
  `crop_sheet_id` bigint NOT NULL,
  PRIMARY KEY (`id`),
  KEY `FKhv9onff4hjb0dh9gsptivh0j2` (`crop_sheet_id`),
  CONSTRAINT `FKhv9onff4hjb0dh9gsptivh0j2` FOREIGN KEY (`crop_sheet_id`) REFERENCES `crop_sheets` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `seedlings` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `lost_quantity` int DEFAULT NULL,
  `notes` text,
  `registration_date` date DEFAULT NULL,
  `sowing_date` date DEFAULT NULL,
  `sown_quantity` int NOT NULL,
  `transplant_date` date DEFAULT NULL,
  `transplanted_quantity` int DEFAULT NULL,
  `crop_sheet_id` bigint NOT NULL,
  PRIMARY KEY (`id`),
  KEY `FK79i4aq9pnciw766tendsovv9x` (`crop_sheet_id`),
  CONSTRAINT `FK79i4aq9pnciw766tendsovv9x` FOREIGN KEY (`crop_sheet_id`) REFERENCES `crop_sheets` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `crops` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `end_date` date DEFAULT NULL,
  `harvested_quantity` int DEFAULT NULL,
  `initial_quantity` int NOT NULL,
  `lost_quantity` int DEFAULT NULL,
  `notes` text,
  `transplant_date` date DEFAULT NULL,
  `crop_sheet_id` bigint NOT NULL,
  `garden_id` bigint NOT NULL,
  PRIMARY KEY (`id`),
  KEY `FK1iq8g7qeh1fuklerhbwa2u7l0` (`crop_sheet_id`),
  KEY `FK8yysertdps84egjg9jw2fam7w` (`garden_id`),
  CONSTRAINT `FK1iq8g7qeh1fuklerhbwa2u7l0` FOREIGN KEY (`crop_sheet_id`) REFERENCES `crop_sheets` (`id`),
  CONSTRAINT `FK8yysertdps84egjg9jw2fam7w` FOREIGN KEY (`garden_id`) REFERENCES `gardens` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `reminders` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `completed_at` datetime(6) DEFAULT NULL,
  `description` text,
  `rain_deferred_on` date DEFAULT NULL,
  `scheduled_date` date NOT NULL,
  `status` enum('CANCELLED','COMPLETED','PENDING') NOT NULL,
  `title` varchar(255) NOT NULL,
  `type` enum('SOWING_END_WARNING','SOWING_START','TRANSPLANT_END_WARNING','TRANSPLANT_START','WATERING') NOT NULL,
  `crop_id` bigint DEFAULT NULL,
  `crop_sheet_id` bigint DEFAULT NULL,
  `garden_id` bigint DEFAULT NULL,
  `seed_id` bigint DEFAULT NULL,
  `seedling_id` bigint DEFAULT NULL,
  `user_id` bigint NOT NULL,
  PRIMARY KEY (`id`),
  KEY `FKn116l0483e3fnl0aw1vd60eub` (`crop_id`),
  KEY `FKg6xhg03aerdis0mfm0lrhg7f3` (`crop_sheet_id`),
  KEY `FKacp5yl13wybi8fg2xt3yg1xbc` (`garden_id`),
  KEY `FKb0du11tss6ufd973b3cs26v8b` (`seed_id`),
  KEY `FK6u2812860v32sebh8ehpyrm8s` (`seedling_id`),
  KEY `FKgibc0ij0e4s7bkldn4xybaanb` (`user_id`),
  CONSTRAINT `FK6u2812860v32sebh8ehpyrm8s` FOREIGN KEY (`seedling_id`) REFERENCES `seedlings` (`id`),
  CONSTRAINT `FKacp5yl13wybi8fg2xt3yg1xbc` FOREIGN KEY (`garden_id`) REFERENCES `gardens` (`id`),
  CONSTRAINT `FKb0du11tss6ufd973b3cs26v8b` FOREIGN KEY (`seed_id`) REFERENCES `seeds` (`id`),
  CONSTRAINT `FKg6xhg03aerdis0mfm0lrhg7f3` FOREIGN KEY (`crop_sheet_id`) REFERENCES `crop_sheets` (`id`),
  CONSTRAINT `FKgibc0ij0e4s7bkldn4xybaanb` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`),
  CONSTRAINT `FKn116l0483e3fnl0aw1vd60eub` FOREIGN KEY (`crop_id`) REFERENCES `crops` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `revoked_sessions` (
  `fingerprint` varchar(64) NOT NULL,
  `expires_at` datetime(6) NOT NULL,
  PRIMARY KEY (`fingerprint`),
  KEY `idx_revoked_session_expiry` (`expires_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
