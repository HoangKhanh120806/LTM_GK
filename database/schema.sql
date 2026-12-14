-- Schema MySQL cho ung dung Chat Client-Server (LTM_GK)
-- Ho tro UTF-8 day du (utf8mb4) de luu tieng Viet va emoji mau

CREATE DATABASE IF NOT EXISTS ltm_chat
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

USE ltm_chat;

-- 1. Bang nguoi dung (dang ky / dang nhap co mat khau ma hoa SHA-256 + salt)
CREATE TABLE IF NOT EXISTS users (
    id INT AUTO_INCREMENT PRIMARY KEY,
    username VARCHAR(50) NOT NULL UNIQUE,
    password_hash VARCHAR(128) NOT NULL,
    salt VARCHAR(64) NOT NULL,
    preferred_lang VARCHAR(10) NOT NULL DEFAULT 'vi',
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    last_login TIMESTAMP NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 2. Bang nhom chat
CREATE TABLE IF NOT EXISTS chat_groups (
    group_id VARCHAR(32) PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    leader_id VARCHAR(32) NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 3. Bang thanh vien nhom (giu thu tu gia nhap de chuyen quyen truong nhom)
CREATE TABLE IF NOT EXISTS group_members (
    group_id VARCHAR(32) NOT NULL,
    client_id VARCHAR(32) NOT NULL,
    join_order INT NOT NULL,
    joined_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (group_id, client_id),
    CONSTRAINT fk_gm_group FOREIGN KEY (group_id)
        REFERENCES chat_groups(group_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 4. Bang luu metadata va du lieu file / tin nhan thoai
CREATE TABLE IF NOT EXISTS chat_files (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    conversation_id VARCHAR(64) NOT NULL,
    sender_id VARCHAR(32) NOT NULL,
    sender_name VARCHAR(100) NOT NULL,
    file_name VARCHAR(255) NOT NULL,
    file_type VARCHAR(20) NOT NULL, -- 'FILE' hoac 'AUDIO'
    file_size BIGINT NOT NULL,
    file_data LONGBLOB NULL,
    storage_path VARCHAR(500) NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_files_conv (conversation_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 5. Bang lich su tin nhan (Chat chung, Chat nhom, Chat rieng)
CREATE TABLE IF NOT EXISTS messages (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    conversation_id VARCHAR(64) NOT NULL, -- 'MSG', 'G1', hoac 'PM:U1:U2'
    chat_type VARCHAR(20) NOT NULL,       -- 'GENERAL', 'GROUP', 'PRIVATE'
    sender_id VARCHAR(32) NOT NULL,
    sender_name VARCHAR(100) NOT NULL,
    sender_ip VARCHAR(64) NULL,
    source_lang VARCHAR(10) NULL,
    target_id VARCHAR(32) NULL,
    content TEXT NOT NULL,
    file_id BIGINT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_msg_conv (conversation_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
