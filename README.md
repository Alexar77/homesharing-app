# HomeSharing

A web application for short stays: owners publish their homes, an administrator approves them, and renters search and ask to book. The project also covers the way to production: tests, a Docker image, Jenkins pipelines, and deployment to virtual machines or Kubernetes.

A team project at Harokopio University of Athens.

![List of homes with filters](docs/homes.png)

## What it does

| Who | Can do |
|---|---|
| Visitor | See the homes, filter them by price, size and number of guests, and sort them by price |
| Renter | Ask to rent a home and follow their requests |
| Owner | Add and edit homes, answer requests, see upcoming and past rentals |
| Administrator | Approve or decline new homes, manage users and rentals |

It can also send emails, for example after registration or when a home is approved (off by default), and it stores uploaded files in MinIO.

## Built with

Java 21, Spring Boot 4.2 (Security, Data JPA, Thymeleaf, Mail, Actuator), PostgreSQL 16, MinIO, Docker, Jenkins, Ansible, Kubernetes.

## From code to production

The work is split into three repositories:

| Repository | What it holds |
|---|---|
| homesharing-app (this one) | The application, its Docker files and the Jenkins pipelines |
| [homesharing-devops](https://github.com/Alexar77/homesharing-devops) | The Kubernetes files that run the application |
| Ansible playbooks (in John's own repository) | Installation of Docker, PostgreSQL, MinIO and the application on the servers |

```mermaid
flowchart LR
    A[homesharing-app] --> J{Jenkins}
    J -- docker / k8s pipeline --> T[Tests] --> I[Image on GitHub Packages]
    I --> K[Kubernetes<br>homesharing-devops]
    T --> D[Docker Compose<br>on a virtual machine]
    J -- ansible pipeline --> V[Two virtual machines<br>database + application]
    P[Ansible playbooks] -. used by every pipeline .-> J
```

| Pipeline | What it does |
|---|---|
| `ansible.Jenkinsfile` | Installs MinIO, PostgreSQL and the application on two virtual machines. Each part can be switched off. |
| `docker.Jenkinsfile` | Runs the tests, builds and publishes the image, then starts the application with Docker Compose on a virtual machine. |
| `k8s.Jenkinsfile` | Runs the tests, builds and publishes the image, then gives the new image to the Kubernetes deployment and waits until it is running. |

## How to run

> **MinIO:** the `minio/minio` image that `docker-compose.yaml` uses can no longer be downloaded (December 2026), so `docker compose up` works only on a computer that already has it. The steps below use MinIO from conda-forge.

You need Java 21, a PostgreSQL 16 database named `homesharing`, and MinIO.

1. Copy the settings file and fill in the database and MinIO logins. The code holds no passwords, so the application does not start without them.

   ```bash
   cp .env.example .env
   ```

2. Start MinIO with the same login as in `.env`:

   ```bash
   conda install -c conda-forge minio-server
   MINIO_ROOT_USER=<user> MINIO_ROOT_PASSWORD=<password> minio server ./minio-data
   ```

3. Build and start the application:

   ```bash
   sh mvnw package
   set -a && . ./.env && set +a
   java -jar target/HomeSharing-0.0.1-SNAPSHOT.jar
   ```

Open http://localhost:8080.

| Setting in `.env` | What it does |
|---|---|
| `ADMIN_EMAIL`, `ADMIN_PASSWORD` | Creates the first administrator |
| `DEMO_DATA=true`, `DEMO_PASSWORD` | Adds demo homes, owners and renters, such as `anna@example.com` and `anna_home@example.com`. For your own computer only. |
| `MAIL_ENABLED=true` and `SPRING_MAIL_...` | Turns on the emails. Without it, nothing is sent. |

## Changes since the coursework version

- **No passwords in the code:** the logins for the database, MinIO and email, the administrator and the demo users now come from settings.
- **Emails are off by default.** The first start and the tests used to send emails to made-up addresses. The demo data now uses `example.com`, which belongs to nobody.
- **Files need a login.** Anyone could upload and download files before.
- **Safer registration:** a visitor could send the ID of an existing user with the form and overwrite that user.
- **Homes are safe from other owners:** the form for a new home accepted fields it does not show. An owner could take over the home of someone else, or approve their own home without the administrator. The registration form had the same problem.
- **Bookings are private:** every logged-in user could see who booked a home and when. Now only its owner and the administrator can.
- **Homes that wait for approval** are visible only to their owner and the administrator, and only the administrator sees the lists of all requests.
- **Missing values:** a booking or a home without all its values shows the form again, with a message. A booking used to end in an error page.
- **Updated libraries:** Spring Boot 3.4.1 is now 4.2.1.
- The health check no longer fails when no mail server is set.

## Known limits

- CSRF protection is switched off.
- Any logged-in user who knows the key of a file can download it.
- An owner can change an approved home without a new approval.
- MinIO is still used, although its Docker image is gone. Replacing it is a larger change.

## Tested

In December 2026, on Linux with Java 21 and with emails off:

- **All 40 test cases pass** (`./mvnw test`). `PermissionTests` checks who may see and change homes, bookings and users.
- The application ran with PostgreSQL and MinIO, and its main pages were opened as administrator, owner, renter and visitor. A home was added, approved and booked, and the booking was accepted.
- The [OSV](https://osv.dev) database listed no known security problems for the libraries inside the application on 27 December 2026.

The Docker files, the Jenkins pipelines and the deployments were not run again.

## Team

- Alex Aratos ([Alexar77](https://github.com/Alexar77))
- John ([John202021](https://github.com/John202021)), who also wrote most of the Ansible playbooks
- Anna ([AnnaMi0](https://github.com/AnnaMi0))
- Giannis Tsitas ([JohnyTs2021](https://github.com/JohnyTs2021))
- and one more teammate
