CREATE DATABASE IF NOT EXISTS ucampus_mart CHARACTER SET utf8mb4;
USE ucampus_mart;

CREATE TABLE IF NOT EXISTS marketplace_lock (
    id TINYINT NOT NULL PRIMARY KEY
) ENGINE=InnoDB;

INSERT INTO marketplace_lock (id) VALUES (1)
ON DUPLICATE KEY UPDATE id = 1;

CREATE TABLE IF NOT EXISTS admin_settings (
    id TINYINT NOT NULL PRIMARY KEY,
    password_hash VARCHAR(255) NOT NULL,
    password_salt VARCHAR(255) NOT NULL,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4;

CREATE TABLE IF NOT EXISTS users (
    handle VARCHAR(24) NOT NULL PRIMARY KEY,
    full_name VARCHAR(100) NOT NULL,
    email VARCHAR(120) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    password_salt VARCHAR(255) NOT NULL,
    role VARCHAR(16) NOT NULL DEFAULT 'STUDENT',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4;

CREATE TABLE IF NOT EXISTS listings (
    id INT NOT NULL PRIMARY KEY,
    owner VARCHAR(24) NOT NULL,
    title LONGTEXT NOT NULL,
    category LONGTEXT NOT NULL,
    item_condition LONGTEXT NOT NULL,
    age_months INT NOT NULL,
    mode VARCHAR(8) NOT NULL,
    -- Store the exact decimal string so Java's BigDecimal values round-trip.
    price LONGTEXT,
    status VARCHAR(10) NOT NULL
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4;

CREATE TABLE IF NOT EXISTS offers (
    id INT NOT NULL PRIMARY KEY,
    requester VARCHAR(24) NOT NULL,
    target_id INT NOT NULL,
    offered_id INT,
    status VARCHAR(16) NOT NULL,
    FOREIGN KEY (target_id) REFERENCES listings (id),
    FOREIGN KEY (offered_id) REFERENCES listings (id)
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4;

CREATE TABLE IF NOT EXISTS reviews (
    id INT NOT NULL PRIMARY KEY,
    offer_id INT NOT NULL,
    reviewer VARCHAR(24) NOT NULL,
    reviewee VARCHAR(24) NOT NULL,
    rating TINYINT NOT NULL,
    comment VARCHAR(300) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_review_once (offer_id, reviewer),
    FOREIGN KEY (offer_id) REFERENCES offers (id),
    FOREIGN KEY (reviewer) REFERENCES users (handle),
    FOREIGN KEY (reviewee) REFERENCES users (handle)
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4;
